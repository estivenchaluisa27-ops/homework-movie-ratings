# cinema-booking-cqrs

A demo application showcasing **CQRS** (Command Query Responsibility Segregation) on top of a hexagonal architecture with DDD.

It simulates ticket sales for **CineCentral**, a fictional cinema chain.

## What the app does

- Shows the movie listings by city, cinema complex and date.
- Lets customers pick seats and buy tickets for a screening.
- Lets customers view their purchased tickets and cancel them.
- Prevents the same seat from being sold twice.
- Lets customers rate a movie they already watched (confirmed purchase and a screening that has started), with a 1 to 5 star score that can be replaced.
- Shows the average rating and rating count of every movie in the showtimes and a ranking of the top rated movies.
- Includes a synchronization laboratory to watch how the read model catches up with the write model.

## How it works

Commands go through the domain and are stored in PostgreSQL. Queries are served only from Redis, using denormalized views.

```mermaid
flowchart LR
    Frontend -->|commands| Domain[Command handlers and domain]
    Domain --> PostgreSQL
    Domain -->|IMMEDIATE| Projectors
    Domain -->|EVENTUAL| Kafka --> Projectors
    Projectors --> Redis
    PostgreSQL -->|scheduled report and rebuild| Redis
    Redis -->|queries| Frontend
```

The read model is synchronized in four ways:

| Strategy | When Redis is updated | Availability |
|---|---|---|
| Immediate | In the request thread, after the commit and before the response | `IMMEDIATE` mode (default) |
| Eventual | When the Kafka consumer receives the event | `EVENTUAL` mode |
| Scheduled | The box office report and the top rated movies ranking are recalculated every 30 seconds | Always |
| On demand | Every view is rebuilt from PostgreSQL | Always |

There is no Outbox: if Kafka is down in `EVENTUAL` mode, the command is still confirmed, the lost event is logged as an error, and a rebuild brings Redis up to date.

### Movie ratings

`MovieRating` is an aggregate that enforces the rating rules:

- `InvalidRatingStarsException` (HTTP 422) when the score is outside 1..5; checked by the aggregate.
- `MovieNotWatchedException` (HTTP 422) when the customer has no `CONFIRMED` purchase for a screening of that movie.
- `ScreeningNotStartedException` (HTTP 422) when the customer has a confirmed purchase but no screening of that movie has started yet.
- `NotFoundException` (HTTP 404) for an unknown movie or customer.
- Rating an already rated movie by the same customer replaces the score and keeps the same `movieRatingId`, so there is one row per `(movie_id, customer_id)`.

The command emits `MovieRated` (`eventId`, `occurredAt`, `movieRatingId`, `movieId`, `customerId`, `stars`). Its Kafka message key is the `movieId`.

Read model keys:

| Key | Structure | Updated by |
|---|---|---|
| `cinema:movie-ratings:{movieId}` | Hash `customerId` → JSON `{stars, ratedAt}` | `MovieRatingProjector`, rebuild |
| `cinema:movie-rating-summary:{movieId}` | String JSON `{movieId, average, ratingCount}` | `MovieRatingProjector`, rebuild |
| `cinema:top-rated-movies` | String JSON `{generatedAt, movies: [{position, movieId, title, average, ratingCount}]}` | `TopRatedMoviesScheduledJob`, rebuild |

`MovieRatingProjector` stores the rating of the customer only when the event is newer than the stored `ratedAt` (duplicate and stale deliveries are ignored), then recomputes the movie summary from the hash. The showtimes adapter reads the summary key to expose `averageRating` and `ratingCount` per movie. `TopRatedMoviesScheduledJob` recalculates the ranking from PostgreSQL with `round(avg(stars), 2)`, ordered by average descending, rating count descending and movie id ascending.

## Tech stack

| Layer | Technology |
|---|---|
| Backend | Java 25, Spring Boot 4, Gradle |
| Write model | PostgreSQL, Flyway |
| Read model | Redis |
| Messaging | Apache Kafka |
| Frontend | React, TypeScript, Vite, MUI |
| Tests | JUnit 5, AssertJ |
| Local infrastructure | Docker Compose |

## Running it

### Everything in Docker

```bash
docker compose --profile app up -d --build
```

### Backend and frontend locally

Requires JDK 25 and Node.js. Start the infrastructure from the repository root:

```bash
docker compose up -d
```

Start the backend:

```bash
cd back/cinema-booking-cqrs
./gradlew bootRun
```

Start the frontend in another terminal:

```bash
cd front
npm install
npm run dev
```

### URLs

| Service | URL |
|---|---|
| Frontend | http://localhost:5173 |
| Backend | http://localhost:8080 |
| Redis Insight | http://localhost:5540 |
| Kafka UI | http://localhost:8085 |

## Switching the synchronization mode

Set these environment variables before starting the backend or Docker Compose:

| Variable | Values | Default |
|---|---|---|
| `CINEMA_SYNCHRONIZATION_MODE` | `IMMEDIATE`, `EVENTUAL` | `IMMEDIATE` |
| `CINEMA_SYNCHRONIZATION_EVENTUAL_ARTIFICIALDELAY` | A duration such as `3s` | `0ms` |
| `CINEMA_SYNCHRONIZATION_MOVIERATINGRANKING_CRON` | A Spring cron expression | `*/30 * * * * *` |

To see eventual consistency in action, use `EVENTUAL` with a `3s` delay, rate a movie and compare PostgreSQL with Redis right away in the laboratory page or watch the average in the showtimes page: the old average stays visible until the consumer projects the event.

The database schema was simplified after the stage tags. If you ran an earlier version, recreate the PostgreSQL volume with `docker compose down -v` before starting again.

## API

### Commands

| Method | Route | Action |
|---|---|---|
| POST | `/api/ticket-purchases` | Buy tickets (`screeningId`, `customerId`, `seatCodes`) → 201 with `ticketPurchaseId` |
| DELETE | `/api/ticket-purchases/{ticketPurchaseId}` | Cancel a purchase |
| POST | `/api/movie-ratings` | Rate a movie (`movieId`, `customerId`, `stars`) → 201 with `movieRatingId`; replaces the customer's score if it exists |

### Queries (Redis only)

| Method | Route | View |
|---|---|---|
| GET | `/api/cinema-complexes` | Complexes with their city |
| GET | `/api/cinema-complexes/{cinemaComplexId}/showtimes?date=` | Showtimes, with `averageRating` and `ratingCount` per movie |
| GET | `/api/screenings/{screeningId}/seat-map` | Seat map |
| GET | `/api/customers/{customerId}/tickets` | Customer tickets |
| GET | `/api/box-office-reports?date=` | Box office report |
| GET | `/api/movies/{movieId}/rating` | Rating summary (`movieId`, `average`, `ratingCount`) |
| GET | `/api/top-rated-movies` | Top rated movies ranking |

### Administration (didactic)

| Method | Route | Action |
|---|---|---|
| GET | `/api/administration/synchronization/status` | Active mode, artificial delay, box office report cron and ranking cron |
| POST | `/api/administration/read-models/rebuild` | On demand rebuild |
| GET | `/api/administration/diagnostics/screenings/{screeningId}/consistency` | Compares taken seats in PostgreSQL with Redis. **Breaks CQRS on purpose**, diagnostics only |

No authentication. The customer is identified with a `customerId` chosen in the frontend among the seeded customers.

## Tests

The integration tests use the Docker Compose infrastructure, with their own PostgreSQL schema, Redis database and Kafka topic:

```bash
docker compose up -d
cd back/cinema-booking-cqrs
./gradlew test
cd ../../front
npm run build
npm run lint
```

The suite has 51 tests in 11 classes:

| Class | Tests |
|---|---|
| `CinemaBookingCqrsApplicationTests` | 1 |
| `TicketPurchaseTest` | 4 |
| `ScreeningTest` | 14 |
| `MovieRatingTest` | 6 |
| `DomainEventEnvelopeTest` | 2 |
| `AdministrationIntegrationTest` | 3 |
| `EventualSynchronizationIntegrationTest` | 1 |
| `EventualMovieRatingSynchronizationIntegrationTest` | 1 |
| `MovieRatingIntegrationTest` | 10 |
| `ReadModelSynchronizationIntegrationTest` | 2 |
| `TicketPurchaseIntegrationTest` | 7 |

`MovieRatingIntegrationTest` covers the aggregate rules at the API level, score replacement, read-only queries from Redis, the scheduled ranking recalculation, the on demand rebuild and duplicate/stale `MovieRated` projection. `EventualMovieRatingSynchronizationIntegrationTest` runs the rating flow in `EVENTUAL` mode with a 700 ms artificial delay.

## Experiments

The `experiments/` directory keeps the scripts and the raw results of the measurements described in `informe/informe.pdf`:

| File | Content |
|---|---|
| `seed-eligibility.sql` | Resets ratings and purchases and seeds started screenings with confirmed purchases for the five customers |
| `rate-batch.ps1` | Sends 20 sequential ratings (4 movies x 5 customers) and records status and client latency in `results/*.csv` |
| `results/immediate.csv`, `eventual-0ms.csv`, `eventual-2s.csv`, `eventual-5s.csv` | Client-side results of each batch |
| `logs/experiment-immediate.log`, `experiment-eventual-0ms.log`, `experiment-eventual-2s.log`, `experiment-eventual-5s.log` | Backend logs of each run (`CMD`, `KAFKA`, `SYNC`, `HTTP`, `JOB` lines) |

## Stages

The project documentation names the stages below. This delivery is published in the fork under the Git tag `homework-movie-ratings`:

| Stage | Content |
|---|---|
| `stage-1-single-database` | Commands and queries separated over a single PostgreSQL database |
| `stage-2-redis-immediate` | Redis read models with immediate synchronization |
| `stage-3-kafka-eventual` | Eventual synchronization with Kafka, box office report and laboratory page |
| `stage-4-movie-ratings` | Movie ratings with average per movie, top rated movies ranking and synchronized read models |

## Documentation

| Path | Content |
|---|---|
| `informe/informe.pdf` | Report: CQRS analysis of the average rating query, solution design, experiments and results |
| `informe/resumen-informe.pdf` | Five-page executive summary of the report |
| `informe/presentacion.pdf` | Presentation of the solution and its evidence |
| `docs/adr/0001-consulta-promedio-calificaciones-postgres-vs-redis.md` | Architecture Decision Record for the rating average query |
| `docs/adr/0002-estrategia-sincronizacion-por-vista.md` | Architecture Decision Record for the production synchronization strategy of each rating view |
