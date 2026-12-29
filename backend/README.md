# CineBook Backend

Spring Boot 3.4.x / Java 21 **modular monolith** for CineBook.

## Package Structure (`com.cinebook`)

- `shared/` — `Clock` (UTC), CORS, dev-only OpenAPI, `TraceIdFilter`, RFC 7807 `GlobalExceptionHandler`, `ApiStatusController`, plus placeholder packages `outbox/` and `idempotency/`
- Feature module placeholders (no business logic in Phase 1): `auth`, `user`, `movie`, `theatre`, `show`, `seatlock`, `booking`, `payment`, `ticket`, `notification`, `review`, `analytics`

## Prerequisites

- Java 21
- Maven 3.9+ (or included Maven Wrapper `mvnw.cmd` / `./mvnw`)
- Docker Compose running PostgreSQL 16 and Redis 7 (from repository root: `docker compose up -d`)

## Configuration

Copy `.env.example` to `.env` or set environment variables directly:

| Variable | Default | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `dev` | Spring profile (`dev` enables Swagger UI) |
| `SERVER_PORT` | `8080` | HTTP server port |
| `DB_URL` | `jdbc:postgresql://localhost:5432/cinebook` | PostgreSQL JDBC URL |
| `DB_USERNAME` | `cinebook` | PostgreSQL user |
| `DB_PASSWORD` | `cinebook_dev` | PostgreSQL password |
| `REDIS_HOST` | `localhost` | Redis host |
| `REDIS_PORT` | `6379` | Redis port |
| `APP_FRONTEND_URL` | `http://localhost:5173` | Allowed CORS origin & future password-reset base URL |

## Run & Verify

```powershell
# Start backend (dev profile)
./mvnw.cmd spring-boot:run

# Run unit tests
./mvnw.cmd test

# Run Testcontainers integration tests (requires Docker)
./mvnw.cmd test -Pintegration-tests

# Package JAR (skip tests)
./mvnw.cmd package -DskipTests
```

## Endpoints (Phase 1)

- `GET /actuator/health` — Database and Redis health check
- `GET /actuator/health/liveness` & `GET /actuator/health/readiness`
- `GET /api/v1/system/status` — Service status & UTC server timestamp
- `GET /swagger-ui.html` — OpenAPI UI (**`dev` profile only**)
