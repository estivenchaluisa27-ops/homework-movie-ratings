# ADR 0001: consulta del promedio de calificaciones — Postgres frente a un modelo de lectura en Redis

- **Estado:** aceptada
- **Fecha:** 2026-12-20
- **Contexto del proyecto:** `cinema-booking-cqrs`, etapa `stage-4-movie-ratings`
- **Documentos relacionados:** `informe/informe.pdf`, `experiments/`, `CLAUDE.md`

## Contexto

La actividad pide analizar, en términos de CQRS, la consulta del **promedio de calificaciones de una película** y construir la solución en la aplicación de cine. Hasta la etapa 3 la aplicación ya separaba comandos (PostgreSQL) y consultas (Redis), con cuatro formas de sincronizar el modelo de lectura: inmediata, eventual por Kafka, programada y bajo demanda.

La consulta de negocio tiene dos variantes:

1. **Promedio de una película:** `average = round(avg(stars), 2)` y `ratingCount` para una película concreta. La necesitan la cartelera, la pantalla de la película y la API.
2. **Películas mejor calificadas:** el ranking global por promedio descendente, luego por número de calificaciones descendente y luego por id de película.

Se comparan dos caminos para responderlas:

- **Camino A, consulta directa a PostgreSQL:** `select round(avg(stars), 2), count(*) from movie_rating where movie_id = ?` y una consulta con `join` y `group by` para el ranking. Es el camino que rompe CQRS porque el lado de lectura leería la tabla del lado de escritura.
- **Camino B, modelo de lectura en Redis:** el comando escribe la calificación en PostgreSQL y publica `MovieRated`; un proyector mantiene los modelos de lectura en Redis y las consultas solo leen Redis.

## Decisión

Se adopta el **camino B**:

- **Escritura:** el agregado `MovieRating` valida el rango de estrellas (1 a 5); el handler valida las reglas de elegibilidad a través del puerto `MovieRatingEligibility` (cliente y película existentes, compra `CONFIRMED` y función ya iniciada). Calificar de nuevo reemplaza las estrellas conservando el `movieRatingId`. El comando publica `MovieRated` con clave Kafka `movieId`, después del commit y según el modo de sincronización activo (`IMMEDIATE` o `EVENTUAL`).
- **Proyección:** `MovieRatingProjector` guarda por película un hash `cinema:movie-ratings:{movieId}` (`customerId` → `{stars, ratedAt}`), ignora eventos duplicados o más antiguos que el `ratedAt` almacenado y recalcula `cinema:movie-rating-summary:{movieId}` (`{movieId, average, ratingCount}`) a partir del hash.
- **Ranking:** `TopRatedMoviesScheduledJob` recalcula `cinema:top-rated-movies` desde PostgreSQL cada 30 segundos (cron configurable `cinema.synchronization.movie-rating-ranking.cron`) y también lo hace el rebuild al arrancar y bajo demanda.
- **Lectura:** `GET /api/movies/{movieId}/rating` y `GET /api/top-rated-movies` leen solo Redis a través de `MovieRatingQueryPort`; la cartelera enriquece cada película con el resumen leído de Redis. Ninguna consulta toca PostgreSQL.
- **Reconstrucción:** `ReadModelRebuilder` restaura los hashes, los resúmenes y el ranking desde PostgreSQL, de modo que el modelo de lectura es prescindible.

## Alternativas consideradas y por qué se descartaron

### 1. Consulta directa a PostgreSQL (camino A)

Se midió como referencia con `EXPLAIN (ANALYZE, BUFFERS)` sobre la misma base de datos de la aplicación:

| Escenario | Promedio por película | Ranking (`join` + `group by`) |
|---|---|---|
| 20 calificaciones (5 de la película) | 0.111 ms, `Seq Scan`, 15 filas descartadas | 0.856 ms |
| 100 020 calificaciones (100 005 de la película) | 13.856 ms, `Seq Scan` de 100 020 filas, 935 buffers | 27.754 ms |

El costo crece con el número de calificaciones (×125 el promedio y ×32 el ranking al pasar de 20 a 100 020 filas) y obliga a que la lectura dependa del esquema de escritura. Se descarta como camino de servicio; se conserva únicamente como consulta de referencia en los experimentos y como fuente del rebuild y del job programado.

### 2. Contadores incrementales en Redis (`HINCRBY` sobre suma, conteo y cliente)

Sería O(1) por evento, pero un evento duplicado o fuera de orden corrompería el promedio de forma permanente; Kafka garantiza al menos una entrega y no ordena entre particiones de distintas claves. Se prefirió recalcular el resumen desde el hash con la guarda `ratedAt > almacenado`, que es idempotente y tolera reentregas y eventos viejos.

### 3. Caché perezosa (leer PostgreSQL y guardar en Redis si falta la clave)

Tras un rebuild o una clave evictada, la primera consulta volvería a golpear PostgreSQL, y la invalidación al reemplazar una calificación quedaría duplicada. El proyecto ya dispone de proyectores, job programado y rebuild; añadir un quinto mecanismo no aporta nada.

### 4. Actualizar el ranking dentro del proyector de cada evento

Funciona, pero el ranking es un agregado global sobre todas las películas; recalcularlo o mantenerlo ordenado en Redis en cada evento es más complejo que un job de 30 segundos que lee el ranking con SQL. Además, la actividad pide explícitamente una consulta programada.

## Consecuencias

### Positivas

- La lectura del promedio y del ranking es de costo constante por clave (`GET` de una cadena), independiente de cuántas calificaciones existan: medido en el log `QRY`, 1.2 ms de media con 20 calificaciones y 0.9 ms con 100 020; el HTTP completo pasó de 2.4 ms a 2.0 ms de media. El número exacto de filas de la base no afecta el costo de lectura.
- El lado de consultas no conoce el dominio ni PostgreSQL.
- El modelo de lectura sigue siendo prescindible: borrar las claves o alterar el ranking se corrige con el rebuild (HTTP 200, `keyCount=129`, ~100 ms).
- Los eventos duplicados o fuera de orden no corrompen el promedio.
- Se pueden observar los modos de sincronización en la práctica: en `EVENTUAL` con retraso de 5 s, las 20 calificaciones de un lote dejan de verse actualizadas hasta que el consumidor las proyecta (lag mínimo 5.3 s, máximo 99.7 s para el lote completo).

### Negativas y compensaciones

- **Costo por evento en el proyector:** recalcular el resumen leyendo todo el hash de la película cuesta O(calificaciones de esa película) por evento. Con 5 clientes es despreciable; con millones de calificaciones por película convendría un promedio incremental con marca de agua por cliente o un recálculo periódico. Se acepta por ser el diseño determinista e idempotente.
- **El ranking se recalcula completo cada 30 s:** con 100 020 filas tarda 27.754 ms (y el job midió 3-5 ms con 20 filas). Con un volumen mucho mayor habría que considerar agregados incrementales o una vista materializada.
- **Consistencia eventual a la vista:** en modo `EVENTUAL` el promedio puede quedar desactualizado unos instantes respecto de PostgreSQL, y si Kafka está caído el evento se pierde (no hay Outbox por decisión del curso) hasta el siguiente rebuild. Ambas situaciones se documentan y se cubren con el rebuild bajo demanda.
- **Claves por película:** el resumen y el hash crecen con el catálogo; el rebuild debe limpiar las claves con prefijo `cinema:*`, como ya hace `ReadModelRebuilder`.

## Evidencia

Los datos completos, scripts y resultados crudos están en `experiments/` y el análisis en `informe/informe.pdf`:

- Lote de 20 calificaciones en cada modo: `experiments/results/immediate.csv`, `eventual-0ms.csv`, `eventual-2s.csv`, `eventual-5s.csv` y sus logs en `experiments/logs/`.
- Pruebas de proyector idempotente: `MovieRatingIntegrationTest#shouldIgnoreDuplicateAndStaleMovieRatedEvents`.
- Rebuild y ranking: `MovieRatingIntegrationTest#shouldRestoreMovieRatingReadModelsWhenRebuilt`, `#shouldRecalculateRankingFromPostgresWhenScheduledJobRuns` y el experimento de alteración del ranking en Redis.
- Escala: `EXPLAIN (ANALYZE, BUFFERS)` ejecutado el 2026-12-20 sobre `cinema.movie_rating` con 20 y 100 020 filas; el registro del log `QRY` de las 25 lecturas HTTP en cada escenario.
