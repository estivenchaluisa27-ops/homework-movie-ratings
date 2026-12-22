# ADR 0002: estrategia de sincronización por vista para calificaciones en producción

- **Estado:** aceptada
- **Fecha:** 2026-12-22
- **Contexto del proyecto:** `cinema-booking-cqrs`, etapa `stage-4-movie-ratings`
- **Documentos relacionados:** `docs/adr/0001-consulta-promedio-calificaciones-postgres-vs-redis.md`, `informe/informe.pdf`, `informe/resumen-informe.pdf`, `experiments/`

## Contexto

El ADR 0001 decide **dónde** se sirve la consulta del promedio de calificaciones (modelo de lectura en Redis frente a consulta directa a PostgreSQL). Esta decisión la complementa respondiendo la pregunta que plantea la actividad para cada vista nueva: **qué método de sincronización se usaría en producción y por qué**. No modifica el código ni los valores por defecto del repositorio; registra la recomendación de despliegue a partir del diseño implementado y de los experimentos realizados.

La aplicación ya dispone de cuatro mecanismos de sincronización: inmediata (en el hilo de la petición), eventual (eventos por Kafka), programada (job con cron configurable) y bajo demanda (rebuild completo desde PostgreSQL). La etapa `stage-4-movie-ratings` agregó las siguientes vistas de lectura:

| Vista | Clave o ubicación | Contenido |
|---|---|---|
| Calificaciones por película | `cinema:movie-ratings:{movieId}` (hash) | `customerId` → `{stars, ratedAt}` |
| Resumen por película | `cinema:movie-rating-summary:{movieId}` (string JSON) | `{movieId, average, ratingCount}` |
| Ranking de mejor calificadas | `cinema:top-rated-movies` (string JSON) | `{generatedAt, movies: [{position, movieId, title, average, ratingCount}]}` |
| Promedio y conteo en la cartelera | Campos `averageRating` y `ratingCount` de cada película en la vista de cartelera | Se leen del resumen al responder; no tienen clave propia |

Criterios usados para decidir: frecuencia de escritura frente a frecuencia de lectura, cuánta desactualización tolera la vista, costo de cómputo del agregado, si conviene o no acoplar la latencia y la disponibilidad del comando a Redis y necesidad de un mecanismo de recuperación.

## Decisión

| Vista nueva | Método recomendado en producción | Mecanismo concreto |
|---|---|---|
| `cinema:movie-ratings:{movieId}` y `cinema:movie-rating-summary:{movieId}` | **Eventual** (Kafka) | `MovieRated` con clave `movieId`; `MovieRatingProjector` idempotente; rebuild como recuperación |
| `cinema:top-rated-movies` | **Programada** (cron) | `TopRatedMoviesScheduledJob` recalcula desde PostgreSQL cada 30 s por defecto (cron configurable) y el rebuild también lo regenera |
| `averageRating` y `ratingCount` en la cartelera | **Derivada del resumen** | `ShowtimesRedisAdapter` lee `cinema:movie-rating-summary:{movieId}` en el momento de la consulta |
| Todas las anteriores tras una pérdida de consistencia | **Bajo demanda** (solo recuperación) | `ReadModelRebuilder` borra las claves `cinema:*` y reconstruye desde PostgreSQL; se ejecuta al arrancar y en `POST /api/administration/read-models/rebuild` |

### 1. Calificaciones por película y resumen por película: sincronización eventual

- **Mensaje y orden:** cada comando confirmado publica `MovieRated` con clave `movieId`. Todas las calificaciones de una misma película caen en la misma partición y conservan su orden relativo, de modo que un reemplazo de estrellas no puede adelantarse a la calificación original; películas distintas siguen procesándose en paralelo.
- **Proyección idempotente:** `MovieRatingProjector` solo escribe el par `{stars, ratedAt}` del cliente si `occurredAt > ratedAt` almacenado; si el evento está duplicado o es más antiguo, no modifica nada. Luego recalcula el resumen desde el hash completo, por lo que el resultado depende solo del último `ratedAt` de cada cliente y no del orden de llegada entre clientes.
- **Por qué eventual y no inmediata:** la calificación es una escritura poco frecuente (como máximo una por cliente y película, con reemplazo) y la vista tolera una desactualización de segundos: tras calificar, la cartelera refresca cada segundo hasta 15 s. En cambio, la inmediata hace que el `POST` espere la escritura en Redis y acopla su latencia y disponibilidad al modelo de lectura. En el lote de 20 calificaciones el costo del comando fue equivalente en los cuatro modos (media HTTP sin la primera petición: 21.6 ms en `IMMEDIATE` frente a 18.4–22.7 ms en `EVENTUAL`; `CMD postgres` 12–14 ms), pero en `IMMEDIATE` la proyección añadió 5.8 ms de media en el hilo HTTP y en `EVENTUAL` se ejecutó en el hilo del consumidor. La ganancia de la inmediata —leer el nuevo promedio al instante— no compensa ese acoplamiento para una vista que no es crítica para confirmar el comando.
- **Desactualización acotada:** con el retraso artificial en 0 ms (valor por defecto), el lote de 20 calificaciones mostró un lag de 17–221 ms (mediana 19 ms, media 29.1 ms), imperceptible para el refresco de la interfaz. Los retrasos artificiales de 2 s y 5 s (lag de hasta 47.5 s y 99.7 s en el lote) son un recurso didáctico para hacer visible la ventana de inconsistencia, no una configuración de producción.
- **Recuperación y mejora para producción:** sin Outbox, si Kafka no está disponible el evento se pierde y el comando igualmente se confirma; el rebuild bajo demanda restaura la consistencia (verificado en el experimento E7: PostgreSQL pasó a 3.60/5 mientras Redis siguió en 4.40/5 y el rebuild, con 129 claves en 100 ms, lo corrigió). En producción se recomienda añadir un Outbox transaccional con reintentos y dead letter topic, además de alertas sobre el lag del consumidor; el rebuild se conserva como última línea de recuperación.

### 2. Ranking de películas mejor calificadas: sincronización programada

- **Por qué programada:** el ranking es un agregado global sobre todas las películas. Recalcularlo o reordenarlo dentro del proyector de cada `MovieRated` obligaría a un cómputo global por evento (o a mantener una estructura ordenada en Redis) y, si se proyectara desde distintas particiones, varias escrituras competirían por la misma clave `cinema:top-rated-movies`. Un job que lee PostgreSQL y escribe una sola clave evita ambos problemas.
- **Costo y frescura:** la consulta SQL completa `round(avg(stars), 2)`, `count(*)` y el orden por promedio descendente, número de calificaciones descendente e id de película. Con 20 calificaciones el job midió 3–5 ms (4 películas); el costo crece con el volumen (0.856 ms en PostgreSQL con 20 calificaciones y 27.754 ms con 100 020), pero queda fuera del camino de la petición. La antigüedad máxima del ranking está acotada por el cron (`*/30 * * * * *` por defecto, configurable con `cinema.synchronization.movie-rating-ranking.cron` / `CINEMA_SYNCHRONIZATION_MOVIERATINGRANKING_CRON`), lo cual es aceptable para una lista de «mejor calificadas».
- **Recuperación:** el rebuild al arrancar y el rebuild bajo demanda invocan el mismo recálculo, así que un ranking alterado o ausente se restaura en la siguiente ejecución del job o en el rebuild. Con volúmenes mucho mayores convendría evaluar una vista materializada o un agregado incremental por película, manteniendo el recálculo periódico.

### 3. Promedio y conteo en la cartelera: derivados del resumen

La cartelera no mantiene una clave nueva: al leer enriquece cada película con `averageRating` y `ratingCount` tomados de `cinema:movie-rating-summary:{movieId}` (0.00 y 0 si la clave no existe). Por lo tanto hereda la estrategia eventual del resumen y no necesita sincronización propia. Si el resumen falta por una eviction o un rebuild incompleto, la vista muestra el valor vacío hasta que el rebuild la restaure; nunca consulta PostgreSQL.

### 4. Rebuild bajo demanda: recuperación operativa, no sincronización primaria

El rebuild no se usa para propagar cambios normales, porque borra todas las claves `cinema:*` y reconstruye todo el modelo de lectura con costo proporcional al volumen. Su función es operativa: arranque con funciones y datos sembrados que no pasaron por eventos, recuperación tras una caída de Kafka o un fallo de proyección, y corrección de claves manipuladas o evictadas. Incluye todas las claves nuevas: los hashes `cinema:movie-ratings:{movieId}`, los resúmenes `cinema:movie-rating-summary:{movieId}` y el ranking. En las mediciones, el rebuild pasó de 121 claves (730–814 ms al arrancar, sin calificaciones) a 129 claves (84–100 ms con 20 calificaciones: 121 + 4 hashes + 4 resúmenes). Para un volumen grande en producción se haría por lotes o con un espacio de claves versionado que permita reconstruir sin dejar la lectura vacía.

## Alternativas consideradas y por qué se descartaron

### 1. Sincronización inmediata para todas las vistas nuevas

Acopla la latencia y la disponibilidad del comando a Redis y, en el ranking, obligaría a un recálculo global en cada calificación. El proyecto la conserva como modo seleccionable (y como valor por defecto para la demo), pero no es la opción recomendada para producción en estas vistas.

### 2. Sincronización eventual también para el ranking

Cada evento dispararía un recálculo global o una actualización ordenada de la clave única del ranking; además, eventos de películas distintas en particiones distintas competirían por la misma clave. La desactualización de hasta 30 s es un costo menor frente a esa complejidad.

### 3. Sincronización programada también para el resumen por película

Aumentaría la ventana de inconsistencia de cada promedio hasta el periodo del cron sin necesidad: el proyector ya calcula el resumen de forma determinista e idempotente a partir del hash y el costo por evento es bajo para la escala esperada.

### 4. Contadores incrementales en Redis para el resumen (`HINCRBY`)

Sería O(1) por evento, pero un evento duplicado o fuera de orden corrompería el promedio de forma permanente. Recalcular desde el hash con la guarda `ratedAt` es más simple de razonar y tolera reentregas y eventos antiguos (descartada también en el ADR 0001).

### 5. Rebuild como mecanismo principal de sincronización

Su costo es O(todo el modelo de lectura) y borra las claves antes de reconstruirlas; sirve para recuperar, no para propagar cada cambio.

## Consecuencias

### Positivas

- El comando de calificación queda desacoplado del modelo de lectura: responde con el commit en PostgreSQL sin esperar a Redis.
- Las consultas se resuelven con un `GET` de tamaño constante: 1.2 ms de media en el log `QRY` con 20 calificaciones y 0.9 ms con 100 020; el HTTP completo pasó de 2.4 ms a 2.0 ms de media.
- La proyección es idempotente: un duplicado real reenviado en Kafka dejó el mismo hash y el mismo resumen (4.40/5), y los eventos antiguos se ignoran.
- El ranking se recalcula fuera del camino de la petición con antigüedad acotada y se restaura con el job o con el rebuild.
- El modelo de lectura sigue siendo prescindible: el rebuild incluye las claves nuevas y restaura hashes, resúmenes y ranking desde PostgreSQL.

### Negativas y compensaciones

- **Ventana de inconsistencia en calificaciones:** con Kafka en 0 ms de retraso el lag observado fue de 17–221 ms en el lote de 20; la interfaz lo absorbe con el refresco periódico. Es el costo de no acoplar el comando a Redis.
- **Sin Outbox:** una caída de Kafka pierde el evento y Redis diverge hasta el siguiente rebuild. En producción se recomienda Outbox con reintentos y dead letter topic, y monitoreo del lag; el rebuild queda como recuperación.
- **Costo del proyector:** recalcular el resumen lee el hash completo de la película (O(calificaciones de esa película) por evento). Con millones de calificaciones por película convendría un promedio incremental con marca de agua por cliente o un recálculo periódico.
- **Ranking con antigüedad acotada:** hasta un periodo de cron (30 s por defecto) y con costo de SQL proporcional al volumen; a gran escala, vista materializada o agregado incremental.
- **Rebuild completo:** borra y reconstruye todas las claves; con volumen alto, hacerlo por lotes o contra un espacio de claves nuevo.

## Evidencia

- Lotes de 20 calificaciones y resultados crudos: `experiments/results/immediate.csv`, `eventual-0ms.csv`, `eventual-2s.csv` y `eventual-5s.csv`; script `experiments/rate-batch.ps1`; semilla `experiments/seed-eligibility.sql`.
- Idempotencia y orden: `MovieRatingIntegrationTest#shouldIgnoreDuplicateAndStaleMovieRatedEvents`, `DomainEventEnvelopeTest#shouldKeyMovieRatedEventsByMovieId` y el experimento E6 del informe (duplicado real en Kafka).
- Sincronización eventual: `EventualMovieRatingSynchronizationIntegrationTest` (la respuesta HTTP sale antes de que Redis cambie y el consumidor actualiza después) y el experimento E2.
- Ranking programado y rebuild: `MovieRatingIntegrationTest#shouldRecalculateRankingFromPostgresWhenScheduledJobRuns`, `#shouldRestoreMovieRatingReadModelsWhenRebuilt` y los experimentos E5, E7 y E9.
- Comparación de lectura PostgreSQL frente a Redis: `experiments/` e informe, sección 6.9; decisión de origen en `docs/adr/0001-consulta-promedio-calificaciones-postgres-vs-redis.md`.
