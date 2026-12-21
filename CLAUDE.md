# cinema-booking-cqrs

Aplicación de ejemplo para la asignatura **Arquitectura de Software** (Tema 2: CQRS). Simula la venta de entradas de una cadena de cines ecuatoriana (cartelera por ciudad y complejo, funciones por formato, selección de butacas) para demostrar:

- Separación de comandos y consultas (CQRS) sobre una arquitectura **hexagonal con DDD**.
- Modelo de escritura relacional en **PostgreSQL** y modelos de lectura desnormalizados en **Redis**.
- Cuatro formas de sincronizar el modelo de lectura: **inmediata** y **eventual** (vía **Kafka**), seleccionables por configuración, más **programada** y **bajo demanda**, siempre activas.
- Logs legibles que muestran tiempos de respuesta y el lag de sincronización.

La marca que se muestra en la interfaz es ficticia: **CineCentral**. No usar nombres, logos ni colores de cadenas reales.

---

## 1. Stack

| Capa | Tecnología |
|---|---|
| Backend | Java 25, Spring Boot 4.x (última estable), Gradle (Groovy DSL) con wrapper |
| Módulos Spring | Web, Data JPA, Data Redis, Spring for Apache Kafka, Validation, Actuator |
| Migraciones | Flyway |
| Modelo de escritura | PostgreSQL |
| Modelos de lectura | Redis |
| Mensajería | Apache Kafka en modo KRaft (un nodo, sin Zookeeper) |
| Frontend | React + TypeScript + Vite, MUI (Material UI) con su tema, React Router, `fetch` nativo |
| Tests | JUnit 5, AssertJ |
| Infraestructura local | Docker Compose en la raíz del repositorio |

Usar las versiones estables actuales de cada imagen y dependencia.

---

## 2. Estructura del monorepo

```
cinema-booking-cqrs/
├── .gitignore
├── CLAUDE.md
├── README.md
├── compose.yaml
├── back/
│   └── cinema-booking-cqrs/
│       ├── build.gradle, settings.gradle
│       ├── gradlew, gradlew.bat, gradle/wrapper/
│       └── src/
│           ├── main/java/dev/jpap/cinema_booking_cqrs/
│           ├── main/resources/
│           │   ├── application.yaml
│           │   ├── logback-spring.xml
│           │   └── db/migration/
│           └── test/java/dev/jpap/cinema_booking_cqrs/
└── front/
    ├── package.json
    ├── vite.config.ts
    └── src/
```

---

## 3. Convenciones de código (obligatorias)

### Nombres
- **Todo en inglés**: clases, métodos, variables, paquetes, tablas, columnas, claves de Redis, topics, endpoints, propiedades de configuración y archivos del frontend.
- **Nombres descriptivos que expresen la intención.** Un lector debe entender qué hace algo sin abrirlo.
- **Nunca abreviaciones**: `repository` y no `repo`, `configuration` y no `config`, `request` y no `req`, `response` y no `res`, `event` y no `evt`, `index` y no `idx`, `seatCount` y no `cnt`, `exception` y no `ex` o `e`. Tampoco en variables de lambdas o bucles: `seat -> ...`, no `s -> ...`.
- Solo se permiten acrónimos universales escritos como palabra: `Id`, `Http`, `Json`, `Url`, `Api`, `Imax`, `Vip`, `Usd`.
- **Nunca nombres genéricos** como `Manager`, `Helper`, `Util`, `Utils`, `Data`, `Info`, `Item`, `Handler` a secas, `Processor`, `Common`, `Misc`, `doWork`, `process`, `handle` a secas, `data`, `result`, `temp`, `value`. Excepción: cuando el nombre genérico sea exactamente la intención (por ejemplo, un `DomainEvent` como interfaz base de todos los eventos).
- Los sufijos describen el rol arquitectónico de forma explícita: `...CommandHandler`, `...QueryHandler`, `...Projector`, `...RedisAdapter`, `...PersistenceAdapter`, `...JpaEntity`, `...Controller`, `...View`.

### Estilo
- **Código sin comentarios.** Ni comentarios de línea, ni de bloque, ni Javadoc, ni TODO. Si algo necesita explicación, se renombra o se extrae a un método con nombre descriptivo.
- Sin Lombok. Usar `record` para comandos, consultas, eventos, vistas y DTOs.
- Inyección por constructor, campos `final`.
- El paquete `domain` es Java puro: **sin anotaciones ni dependencias de Spring, JPA, Jackson, Redis ni Kafka**.
- Las entidades JPA viven solo en infraestructura y se traducen con mappers explícitos.
- Errores HTTP con `ProblemDetail` desde un `@RestControllerAdvice`.
- El frontend sigue las mismas reglas de nombres y tampoco lleva comentarios.

---

## 4. Dominio

### Datos de referencia (catálogo)
El catálogo (complejos con su ciudad, salas, películas y clientes) vive solo en tablas de Postgres y en las vistas de Redis. **El dominio no lo modela**: solo conoce lo que necesita para hacer cumplir las reglas.
- `ScreeningFormat`: formato de la sala.
- `SeatLayout`: filas `A..J` y butacas por fila.

### `ScreeningFormat`
`STANDARD`, `THREE_DIMENSIONAL`, `IMAX`, `VIP`, cada uno con precio base en USD: 5.50, 7.00, 9.50 y 12.00.

### Agregado `Screening` (función)
- Formato + distribución de butacas de su sala + fecha y hora de inicio. El precio por butaca es el precio base del formato.
- Mantiene el conjunto de butacas ocupadas.
- No se programan funciones por comando: vienen sembradas por la migración repetible.
- Es el guardián de la regla principal: **una butaca no se vende dos veces**.

### Agregado `TicketPurchase` (compra)
- Cliente, función, butacas, total y estado (`CONFIRMED`, `CANCELLED`).

### Agregado `MovieRating` (calificación)
- Cliente, película, estrellas (1 a 5) y fecha de calificación. Un cliente tiene como máximo una calificación por película: calificar de nuevo reemplaza las estrellas y conserva el mismo `movieRatingId`.
- Las reglas de elegibilidad (película y cliente existentes, compra confirmada y función iniciada) se consultan a través del puerto `MovieRatingEligibility`; el agregado solo valida el rango de estrellas.

### Value objects
`ScreeningId`, `TicketPurchaseId`, `CustomerId`, `SeatCode` (fila + número, por ejemplo `F7`), `Money` (`BigDecimal` + moneda USD), `MovieId`, `MovieRatingId`.

### Reglas de negocio
1. No se pueden comprar butacas ocupadas → `SeatAlreadyTakenException`.
2. No se pueden comprar butacas que no existen en la sala → `SeatNotInAuditoriumException`.
3. No se puede comprar para una función que ya empezó → `ScreeningAlreadyStartedException`.
4. Entre 1 y 10 butacas por compra → `InvalidSeatQuantityException`.
5. Una compra solo se cancela hasta 2 horas antes del inicio → `CancellationDeadlineExceededException`.
6. Al cancelar, las butacas vuelven a quedar libres en la función. Cancelar una compra ya cancelada no hace nada.
7. La calificación debe tener entre 1 y 5 estrellas → `InvalidRatingStarsException`.
8. Solo se califica una película con una compra `CONFIRMED` del cliente → `MovieNotWatchedException`.
9. La calificación solo se permite cuando al menos una función comprada de esa película ya empezó → `ScreeningNotStartedException`.
10. Repetir la calificación reemplaza las estrellas y registra un nuevo `MovieRated`.

### Excepciones
- `BusinessRuleViolationException` es la base de las reglas de negocio anteriores (HTTP 422, salvo `SeatAlreadyTakenException` que es 409) y expone `ruleName()`.
- `NotFoundException` para función, compra, cliente, película o calificación inexistente (HTTP 404).
- Un código de butaca mal formado lanza `IllegalArgumentException` (HTTP 400).
- Un conflicto de bloqueo optimista al cancelar se deja subir como `OptimisticLockingFailureException` (HTTP 409).

### Eventos de dominio
Interfaz base `DomainEvent` con `eventId` (UUID), `occurredAt` (`Instant`) y `aggregateId`.

- `TicketsPurchased` (`ticketPurchaseId`, `screeningId`, `customerId`, butacas, total)
- `TicketPurchaseCancelled` (`ticketPurchaseId`, `screeningId`, `customerId`, butacas liberadas)
- `MovieRated` (`movieRatingId`, `movieId`, `customerId`, `stars`)

`TicketPurchase` y `MovieRating` **registran** sus eventos internamente (`AggregateRoot`); la capa de aplicación los extrae y los entrega al puerto de publicación.

### Concurrencia
- Bloqueo optimista con versión en la persistencia de `Screening`.
- Restricción única `(screening_id, seat_code)` en la tabla de butacas vendidas como última línea de defensa.
- Ambos conflictos se traducen a `SeatAlreadyTakenException` → HTTP 409.
- Restricción única `(movie_id, customer_id)` en `movie_rating` como última línea de defensa contra calificaciones duplicadas del mismo cliente; el `MovieRatingCommandHandler` busca la calificación existente y la reemplaza.

---

## 5. Arquitectura hexagonal

```
dev.jpap.cinema_booking_cqrs
├── domain
│   ├── catalog              ScreeningFormat, SeatLayout, MovieId
│   ├── screening            Screening, SeatCode, ScreeningId
│   ├── purchase             TicketPurchase, TicketPurchaseId, CustomerId, TicketPurchaseStatus
│   ├── rating               MovieRating, MovieRatingId
│   ├── shared               Money, DomainEvent, AggregateRoot
│   ├── event                TicketsPurchased, TicketPurchaseCancelled, MovieRated
│   ├── exception            BusinessRuleViolationException y sus reglas, NotFoundException
│   └── port                 ScreeningRepository, TicketPurchaseRepository, CustomerRepository, DomainEventPublisher,
│                            MovieRatingRepository, MovieRatingEligibility
├── application
│   ├── command              PurchaseTicketsCommand + PurchaseTicketsCommandHandler,
│   │                        CancelTicketPurchaseCommand + CancelTicketPurchaseCommandHandler,
│   │                        RateMovieCommand + RateMovieCommandHandler,
│   │                        TransactionalCommandExecution
│   ├── query                puertos de lectura y sus vistas (records), incluido MovieRatingQueryPort
│   ├── projection           ReadModelProjector, ProjectionDispatcher, SynchronizationMode
│   └── diagnostics          ScreeningConsistencyDiagnostic
└── infrastructure
    ├── web
    │   ├── command          TicketPurchaseCommandController, MovieRatingCommandController
    │   ├── query            ShowtimesQueryController, SeatMapQueryController, MovieRatingQueryController, ...
    │   └── administration   SynchronizationAdministrationController, DiagnosticsController
    ├── persistence          JPA entities, Spring Data repositories, *PersistenceAdapter (con su traducción a dominio)
    ├── readmodel            *RedisAdapter (implementan los puertos de lectura), *Projector (implementan ReadModelProjector)
    ├── synchronization
    │   ├── immediate        SynchronousDomainEventPublisher
    │   ├── eventual         KafkaDomainEventPublisher, KafkaDomainEventConsumer, DomainEventEnvelope
    │   ├── scheduled        BoxOfficeReportScheduledJob, TopRatedMoviesScheduledJob (leen Postgres con SQL y escriben Redis)
    │   └── ondemand         ReadModelRebuilder (lee Postgres con SQL y escribe Redis), ReadModelRebuildOnStartup
    ├── logging              filtro HTTP, medición de tiempos de consultas
    └── configuration        SynchronizationProperties, beans condicionales
```

### Reglas de la arquitectura
- **El lado de comandos** pasa por el dominio: controller → command handler → agregado → repositorio → publicación de eventos.
- **El lado de consultas no toca el dominio ni Postgres**: controller → puerto de lectura → adaptador Redis → vista.
- **Los proyectores son idénticos en ambos modos de sincronización.** `ProjectionDispatcher` recibe un `DomainEvent` y lo entrega a todos los `ReadModelProjector` interesados. Lo único que cambia entre modos es **cómo llega el evento al dispatcher**.
- **Los proyectores deben ser idempotentes.** Kafka puede entregar un evento más de una vez. Por ejemplo, las butacas disponibles de la cartelera se calculan al leer con `SCARD` sobre el set de ocupadas, nunca con `DECR`.
- El rebuild y el reporte de taquilla leen Postgres directamente desde infraestructura con SQL plano: no pasan por el dominio ni por puertos propios.
- La entrega de eventos ocurre **solo después del commit** de la transacción del comando (`TransactionSynchronization#afterCommit`). Si la transacción falla, no se publica nada.

---

## 6. Sincronización

### Configuración (`application.yaml`)

```yaml
cinema:
  synchronization:
    mode: IMMEDIATE
    eventual:
      topic: cinema.ticketing.domain-events
      consumer-group: cinema-read-model-projection
      artificial-delay: 0ms
    box-office-report:
      cron: "*/30 * * * * *"
    movie-rating-ranking:
      cron: "*/30 * * * * *"
    rebuild-on-startup: true
```

Cada propiedad se puede sobrescribir con variables de entorno (`CINEMA_SYNCHRONIZATION_MODE=EVENTUAL`) para cambiar de modo desde el compose sin recompilar. En las variables de entorno se quitan los guiones: `artificial-delay` es `CINEMA_SYNCHRONIZATION_EVENTUAL_ARTIFICIALDELAY` y `movie-rating-ranking.cron` es `CINEMA_SYNCHRONIZATION_MOVIERATINGRANKING_CRON`.

### Modo `IMMEDIATE`
- Bean activo: `SynchronousDomainEventPublisher` (`@ConditionalOnProperty`).
- Después del commit llama a `ProjectionDispatcher` **en el mismo hilo de la petición**. La respuesta HTTP sale cuando Redis ya está actualizado.
- Si Redis falla: la compra queda confirmada (Postgres es la fuente de verdad), se registra un `ERROR` que indica ejecutar el rebuild y la respuesta sigue siendo exitosa.
- En este modo no se crean beans de Kafka ni se conecta al broker.

### Modo `EVENTUAL`
- Beans activos: `KafkaDomainEventPublisher` y `KafkaDomainEventConsumer`.
- Después del commit, el publicador envía un `DomainEventEnvelope` en JSON: `eventId`, `eventType`, `occurredAt`, `aggregateId`, `correlationId`, `payload`.
- **La clave del mensaje es el `screeningId`** para los eventos de compra (conserva el orden de los eventos de una misma función) y el `movieId` para `MovieRated` (conserva el orden de las calificaciones de una misma película).
- El `correlationId` viaja también como header de Kafka.
- El consumidor (misma aplicación, grupo propio) deserializa, espera `artificial-delay` si es mayor que cero y llama a `ProjectionDispatcher`.
- El tiempo máximo de bloqueo del productor se configura en 2 segundos. Si Kafka no está disponible, la compra se confirma igual y se registra un `ERROR` con el evento perdido.
- El hueco entre el commit en Postgres y el envío a Kafka **se deja intencionalmente** (no implementar Outbox).

### Programada (siempre activa)
- `BoxOfficeReportScheduledJob` recalcula desde Postgres el reporte de taquilla del día por complejo (entradas vendidas, recaudación, ocupación por función) y lo escribe en Redis. Cron configurable con `cinema.synchronization.box-office-report.cron`.
- `TopRatedMoviesScheduledJob` recalcula desde Postgres el ranking de películas mejor calificadas (`round(avg(stars), 2)` descendente, luego número de calificaciones descendente, luego `movie.id`) y lo escribe en Redis. Cron configurable con `cinema.synchronization.movie-rating-ranking.cron`.

### Bajo demanda (siempre disponible)
- `ReadModelRebuilder` borra todas las claves de la aplicación en Redis y reconstruye todos los modelos de lectura desde Postgres.
- Se expone en `POST /api/administration/read-models/rebuild`.
- Al arrancar, si `rebuild-on-startup` es `true`, se ejecuta siempre (cada día se siembran funciones nuevas sin pasar por eventos).

---

## 7. Modelos de lectura (Redis)

Todas las claves llevan el prefijo `cinema:`. Valores complejos serializados en JSON.

| Vista | Clave | Estructura | Se actualiza con |
|---|---|---|---|
| Complejos con su ciudad | `cinema:cinema-complexes` | String (JSON) | rebuild |
| Cartelera de un complejo por fecha | `cinema:showtimes:{cinemaComplexId}:{date}` | String (JSON): películas con sus funciones, formato, hora y precio. Las butacas disponibles se calculan al leer con `SCARD` del set de ocupadas | rebuild |
| Mapa de butacas | `cinema:seat-map:{screeningId}:layout` + `cinema:seat-map:{screeningId}:taken-seats` | String (JSON) + Set | rebuild, `TicketsPurchased`, `TicketPurchaseCancelled` |
| Entradas del cliente | `cinema:customer-tickets:{customerId}` | Hash `ticketPurchaseId` → JSON | rebuild, `TicketsPurchased`, `TicketPurchaseCancelled` |
| Reporte de taquilla | `cinema:box-office-report:{date}` | Hash `cinemaComplexId` → JSON | job programado, rebuild |
| Calificaciones de una película | `cinema:movie-ratings:{movieId}` | Hash `customerId` → JSON `{stars, ratedAt}` | `MovieRated`, rebuild |
| Promedio de una película | `cinema:movie-rating-summary:{movieId}` | String (JSON): `movieId`, `average` (2 decimales), `ratingCount` | `MovieRated`, rebuild |
| Películas mejor calificadas | `cinema:top-rated-movies` | String (JSON): `generatedAt` y `movies` con `position`, `movieId`, `title`, `average`, `ratingCount` | job programado, rebuild |

Proyectores: `SeatMapProjector`, `CustomerTicketsProjector`, `MovieRatingProjector`. El lag de cada evento solo se muestra en los logs `SYNC`. La vista de cartelera enriquece cada película con `averageRating` y `ratingCount` leídos de `cinema:movie-rating-summary:{movieId}`. `MovieRatingProjector` ignora eventos duplicados o más antiguos que el `ratedAt` almacenado y recalcula el resumen desde el hash de calificaciones.

---

## 8. API

### Comandos
| Método | Ruta | Acción |
|---|---|---|
| POST | `/api/ticket-purchases` | Comprar entradas (`screeningId`, `customerId`, `seatCodes`) → 201 con `ticketPurchaseId` |
| DELETE | `/api/ticket-purchases/{ticketPurchaseId}` | Cancelar una compra |
| POST | `/api/movie-ratings` | Calificar una película (`movieId`, `customerId`, `stars`) → 201 con `movieRatingId`; reemplaza la calificación previa del cliente si existe |

### Consultas (solo Redis)
| Método | Ruta | Vista |
|---|---|---|
| GET | `/api/cinema-complexes` | Complejos con su ciudad |
| GET | `/api/cinema-complexes/{cinemaComplexId}/showtimes?date=` | Cartelera, con `averageRating` y `ratingCount` por película |
| GET | `/api/screenings/{screeningId}/seat-map` | Mapa de butacas |
| GET | `/api/customers/{customerId}/tickets` | Entradas del cliente |
| GET | `/api/box-office-reports?date=` | Reporte de taquilla |
| GET | `/api/movies/{movieId}/rating` | Resumen de calificaciones (`movieId`, `average`, `ratingCount`) |
| GET | `/api/top-rated-movies` | Ranking de películas mejor calificadas |

### Administración (didáctica)
| Método | Ruta | Acción |
|---|---|---|
| GET | `/api/administration/synchronization/status` | Modo activo, retraso artificial, cron del reporte y cron del ranking |
| POST | `/api/administration/read-models/rebuild` | Rebuild bajo demanda |
| GET | `/api/administration/diagnostics/screenings/{screeningId}/consistency` | Compara las butacas ocupadas en Postgres con las de Redis. **Rompe CQRS a propósito**, solo para diagnóstico |

Sin autenticación. El cliente se identifica con un `customerId` elegido en el frontend entre clientes sembrados.

---

## 9. Persistencia (PostgreSQL)

- Esquema `cinema`, migraciones Flyway versionadas.
- Tablas: `cinema_complex` (con columna `city`), `auditorium` (formato y distribución de butacas), `movie`, `customer`, `screening` (con `version`), `screening_sold_seat` (único `(screening_id, seat_code)`), `ticket_purchase`, `ticket_purchase_seat`, `movie_rating` (único `(movie_id, customer_id)`, `stars` entre 1 y 5).
- Datos semilla:
  - 3 complejos (uno en Quito, Guayaquil y Cuenca), 2 o 3 salas por complejo con formatos variados (al menos una IMAX y una VIP).
  - 4 películas ficticias, 5 clientes.
  - Tres funciones por sala para hoy y los 3 días siguientes, relativas a `CURRENT_DATE`, para que la demo funcione en cualquier fecha.
- Salas estándar de 10 filas × 12 butacas; VIP de 4 filas × 8 butacas.

---

## 10. Logs

Objetivo: **pocos, legibles y con tiempos**. Una línea por cosa relevante, nunca volcados de objetos.

### Reglas
- Formato: `HH:mm:ss.SSS [hilo acortado] [ETIQUETA] mensaje clave=valor`.
- El hilo se muestra porque evidencia la diferencia entre modos: en `IMMEDIATE` la proyección ocurre en el hilo HTTP; en `EVENTUAL`, en el hilo del consumidor de Kafka.
- Etiquetas fijas, alineadas a 5 caracteres: `HTTP`, `CMD`, `QRY`, `SYNC`, `KAFKA`, `JOB`.
- `correlationId` en el MDC: se genera por petición, se reemplaza por el `ticketPurchaseId` cuando existe y viaja en el header de Kafka para que el consumidor lo restaure.
- Hibernate, Spring, Flyway, Lettuce y el cliente de Kafka en `WARN`. El paquete de la aplicación en `INFO`.
- Al arrancar, una única línea resumen con el modo activo, el retraso artificial, el cron del reporte y el cron del ranking.

### Qué se registra
| Etiqueta | Cuándo | Campos |
|---|---|---|
| `HTTP` | al terminar cada petición a `/api` | método, ruta, estado, `total` en ms |
| `CMD` | al terminar un command handler | nombre del comando, ids relevantes, butacas, `postgres` en ms |
| `QRY` | al terminar un query handler | nombre de la consulta, `redis` en ms |
| `SYNC` | al terminar el dispatch de un evento | modo, tipo de evento, número de proyectores, `redis` en ms, `lag` en ms (`now - occurredAt`) |
| `KAFKA` | al publicar un evento | tipo de evento, `key`, partición, offset |
| `JOB` | al terminar el job programado o un rebuild | nombre, cantidades, `total` en ms; `TopRatedMovies movies=X total=Yms` |
| `CMD` en `WARN` | rechazo por regla de negocio | regla violada |

### Salida esperada

```
10:15:02.114 [exec-3        ] [CMD  ] PurchaseTickets ticketPurchase=7f3a screening=1042 seats=[F7,F8] postgres=18ms
10:15:02.121 [exec-3        ] [SYNC ] IMMEDIATE TicketsPurchased projectors=4 redis=6ms lag=7ms
10:15:02.122 [exec-3        ] [HTTP ] POST /api/ticket-purchases 201 total=27ms

10:15:02.114 [exec-3        ] [CMD  ] PurchaseTickets ticketPurchase=7f3a screening=1042 seats=[F7,F8] postgres=18ms
10:15:02.117 [exec-3        ] [KAFKA] published TicketsPurchased key=1042 partition=2 offset=388
10:15:02.118 [exec-3        ] [HTTP ] POST /api/ticket-purchases 201 total=22ms
10:15:02.163 [consumer-0    ] [SYNC ] EVENTUAL TicketsPurchased projectors=4 redis=5ms lag=49ms

10:15:03.010 [exec-5        ] [QRY  ] SeatMap screening=1042 redis=1ms
10:15:03.011 [exec-5        ] [HTTP ] GET /api/screenings/1042/seat-map 200 total=3ms
10:15:04.220 [exec-7        ] [CMD  ] WARN PurchaseTickets rejected rule=SeatAlreadyTaken seats=[F7]
10:15:30.000 [scheduling-1  ] [JOB  ] BoxOfficeReport cinemaComplexes=4 screenings=42 total=85ms
10:15:30.010 [scheduling-1  ] [JOB  ] TopRatedMovies movies=4 total=3ms
10:16:10.402 [exec-9        ] [JOB  ] ReadModelRebuild keys=318 total=640ms
10:17:05.220 [exec-3        ] [CMD  ] RateMovie movie=4 customer=5 stars=5 postgres=29ms
10:17:05.228 [exec-3        ] [KAFKA] published MovieRated key=4 partition=1 offset=15
10:17:05.230 [exec-3        ] [HTTP ] POST /api/movie-ratings 201 total=40ms
10:17:10.240 [consumer-0    ] [SYNC ] EVENTUAL MovieRated projectors=1 redis=4ms lag=5037ms
10:17:12.990 [exec-2        ] [CMD  ] WARN RateMovie rejected rule=MovieNotWatched movie=4 customer=5 stars=5
```

---

## 11. Frontend

React + TypeScript + Vite + **MUI**. Proxy de Vite hacia el backend en `/api`. Interfaz en español, código en inglés. Estética de app de cine (fondo oscuro, carteles con placeholders generados, sin imágenes de películas reales).

### Estilos con MUI
- Un único tema en `theme.ts` con `createTheme`: modo oscuro y la paleta de CineCentral (primario, secundario y colores para butaca libre, ocupada, seleccionada y VIP). `ThemeProvider` y `CssBaseline` en la raíz.
- Usar componentes de MUI para todo: `AppBar`, `Container`, `Grid`, `Stack`, `Card`, `Tabs`, `Chip`, `Button`, `Select`, `Table`, `Alert`, `Snackbar`, `CircularProgress`, `Dialog`.
- Personalizar solo con el tema y la prop `sx`. **Sin archivos `.css`**, sin CSS Modules y sin `styled-components` aparte.
- El mapa de butacas se arma con `Box` en CSS grid vía `sx` y cada butaca es un `ButtonBase` o `IconButton` con su color según el estado.
- Iconos de `@mui/icons-material`.

### Páginas
1. **`ShowtimesPage`**: selector de ciudad y complejo, selector de fecha (hoy + 3 días), películas con sus funciones agrupadas por formato y hora, butacas disponibles por función. Cada película muestra su promedio y número de calificaciones (`RatingStars`), un botón **Calificar** que abre `MovieRatingDialog` (1 a 5 estrellas, envía `POST /api/movie-ratings` con el cliente activo) y, tras enviar, refresca cada segundo hasta 15 segundos para ver el promedio actualizado cuando el evento se proyecta.
2. **`TopRatedMoviesPage`** (ruta `/top-rated-movies`, enlace **Mejor calificadas** en la barra): tabla con puesto, película, promedio y número de calificaciones desde `/api/top-rated-movies`, con botón para actualizar.
3. **`SeatSelectionPage`**: mapa de la sala (pantalla arriba, filas con letra), butacas libres, ocupadas y seleccionadas diferenciadas, total en USD, botón de compra. Muestra el error de dominio si la butaca ya fue vendida y refresca el mapa.
4. **`CustomerTicketsPage`**: entradas del cliente activo. Tras una compra, si la entrada aún no aparece (modo eventual), muestra un estado "procesando" y consulta periódicamente hasta que aparece o pasan 15 segundos.
5. **`SynchronizationLabPage`**:
   - modo activo y retraso artificial
   - botón de rebuild con el resultado (claves y tiempo)
   - comparación de consistencia Postgres vs Redis para una función, con las diferencias resaltadas
   - reporte de taquilla

Barra superior con el selector de cliente (persistido en `localStorage`) y un indicador del modo de sincronización activo.

---

## 12. Docker Compose (`compose.yaml` en la raíz)

| Servicio | Puerto host | Notas |
|---|---|---|
| `postgres` | 5432 | volumen persistente, healthcheck |
| `redis` | 6379 | healthcheck |
| `redis-insight` | 5540 | visor de claves |
| `kafka` | 9092 | KRaft, un nodo, listener interno para contenedores y externo para el host, creación automática del topic con 3 particiones |
| `kafka-ui` | 8085 | visor de topics, offsets y lag del consumidor |
| `backend` | 8080 | perfil `app`, variable `CINEMA_SYNCHRONIZATION_MODE` |
| `frontend` | 5173 | perfil `app` |

- `docker compose up -d` levanta solo la infraestructura para desarrollar con el backend y el frontend en local.
- `docker compose --profile app up -d` levanta todo.
- El backend arranca aunque Kafka no esté disponible cuando el modo es `IMMEDIATE`.

---

## 13. Tests

- **Dominio** (obligatorio): todas las reglas de negocio de `Screening`, `TicketPurchase` y `MovieRating`, registro de eventos.
- **Proyectores**: idempotencia (aplicar dos veces el mismo evento deja el mismo estado), contra el Redis del compose. Para `MovieRatingProjector` se cubren eventos duplicados y fuera de orden (`MovieRatingIntegrationTest#shouldIgnoreDuplicateAndStaleMovieRatedEvents`).
- **Integración**: flujo de compra completo en ambos modos contra la infraestructura del compose (Postgres, Redis, Kafka); compras concurrentes sobre la misma butaca, donde solo una se confirma. Flujo de calificación: reglas de elegibilidad, reemplazo de la calificación, consultas servidas solo desde Redis, ranking programado, rebuild y proyección eventual (`MovieRatingIntegrationTest`, `EventualMovieRatingSynchronizationIntegrationTest`). Las funciones de prueba se insertan con SQL y luego se ejecuta el rebuild.
- Nombres de tests descriptivos en inglés: `shouldRejectPurchaseWhenSeatIsAlreadyTaken`.

---

## 14. Etapas de implementación

Cada etapa termina compilando, con tests en verde y un tag de Git.

### Etapa 1: `stage-1-single-database`
- Monorepo, compose con Postgres, backend con dominio completo, migraciones y datos semilla.
- Command handlers y controllers de comandos.
- Puertos de lectura implementados **temporalmente con adaptadores sobre Postgres** (proyecciones planas con consultas JPA/SQL), demostrando CQRS con una sola base de datos.
- Frontend: `ShowtimesPage`, `SeatSelectionPage`, `CustomerTicketsPage`.
- Logs `HTTP`, `CMD`, `QRY`.

### Etapa 2: `stage-2-redis-immediate`
- Redis y RedisInsight en el compose.
- Proyectores, `ProjectionDispatcher`, `SynchronousDomainEventPublisher`.
- Se reemplazan los adaptadores de lectura de Postgres por adaptadores Redis **sin tocar controllers ni dominio**.
- Rebuild bajo demanda y al arrancar.
- Logs `SYNC`.

### Etapa 3: `stage-3-kafka-eventual`
- Kafka y Kafka UI en el compose.
- `KafkaDomainEventPublisher`, `KafkaDomainEventConsumer`, propiedad `cinema.synchronization.mode`, retraso artificial.
- `BoxOfficeReportScheduledJob`, top de películas.
- Endpoints de administración y `SynchronizationLabPage`.
- Logs `KAFKA` y `JOB`, propagación de `correlationId` por Kafka.

### Etapa 4: `stage-4-movie-ratings`
- Agregado `MovieRating`, comando `RateMovie` (`POST /api/movie-ratings`) y reglas de elegibilidad (compra confirmada y función iniciada).
- Evento `MovieRated` con clave Kafka `movieId`, proyector idempotente `MovieRatingProjector`.
- Vistas `cinema:movie-ratings:{movieId}`, `cinema:movie-rating-summary:{movieId}` y `cinema:top-rated-movies`.
- `TopRatedMoviesScheduledJob` (cron `cinema.synchronization.movie-rating-ranking.cron`) y soporte en `ReadModelRebuilder`.
- Consultas `GET /api/movies/{movieId}/rating` y `GET /api/top-rated-movies`; promedio y número de calificaciones en la cartelera.
- Frontend: promedio y estrellas en `ShowtimesPage`, `MovieRatingDialog`, `TopRatedMoviesPage`.
- Informe, presentación, ADR y experimentos en `informe/`, `docs/adr/` y `experiments/`.

---

## 15. Fuera de alcance

- Autenticación y pagos.
- Patrón Outbox, reintentos y dead letter topics (se tratan en la unidad de arquitecturas orientadas a eventos).
- Event Sourcing.
- Bloqueo temporal de butacas mientras se paga.
