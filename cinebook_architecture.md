# CineBook — Final Architecture Specification (v1.0)

> [!IMPORTANT]
> **Status:** Finalized for pre-implementation review. **No application code has been written yet.**
> Key decision locked in: **Strict fail-closed Redis policy** for v1 (`HTTP 503` on Redis outage; single `RedisSeatLockStrategy` behind an extensible `SeatLockPort` interface; no dual locking implementation in v1).
> Scope locked in: **Modular monolith** — no Kafka, microservices, or Kubernetes.

---

## Table of Contents
1. [Final Architecture](#1-final-architecture)
2. [Complete Database Design](#2-complete-database-design)
3. [Complete API Specification](#3-complete-api-specification)
4. [Booking, Payment & Transaction Workflows](#4-booking-payment--transaction-workflows)
5. [Failure-Handling Strategy](#5-failure-handling-strategy)
6. [Testing Plan & Updated Implementation Roadmap](#6-testing-plan--updated-implementation-roadmap)
7. [Technical Decisions & Trade-Offs (ADRs)](#7-technical-decisions--trade-offs-adrs)
8. [Unresolved Questions & Default Assumptions](#8-unresolved-questions--default-assumptions)

---

## 1. Final Architecture

### 1.1 High-Level System Architecture

```mermaid
flowchart LR
    Client["React + Vite Client (JS, Tailwind, STOMP)"]
    API["Spring Boot 3 Modular Monolith (REST + WebSocket/STOMP)"]
    Auth["Security Filter Chain (JWT + RBAC + Rate Limit)"]
    Port["SeatLockPort (Extensible Interface)"]
    RedisLock["RedisSeatLockStrategy (v1 Strict Fail-Closed)"]
    PG[("PostgreSQL 16 (Authoritative Store + Constraints)")]
    Redis[("Redis 7 (Two-Phase Lua Seat Locks + Cache)")]
    Sched["Spring Scheduler (Expiry, Reconciler, Refunds, Outbox)"]
    Mail["Mailpit / SMTP (Async Notifications)"]

    Client -->|"HTTPS / REST + Bearer JWT"| Auth
    Client -->|"WSS / STOMP (/topic, /user/queue)"| API
    Auth --> API
    API --> Port
    Port --> RedisLock
    RedisLock -->|"Two-Phase Atomic Lua + TTL"| Redis
    API -->|"Transactions, FOR UPDATE, Partial Unique Index"| PG
    Sched -->|"SKIP LOCKED Reapers & Outbox"| PG
    Sched -->|"Reconcile Stale Keys"| Redis
    Sched -->|"After-Commit Events"| API
    Sched -->|"Email Dispatch"| Mail
```

### 1.2 Backend Modular Monolith Structure (`com.cinebook`)

Package-by-feature inside a single Spring Boot 3.x / Java 21 deployable unit:

```text
backend/src/main/java/com/cinebook/
├── CineBookApplication.java
├── shared/                     # Kernel: ProblemDetail errors, GlobalExceptionHandler, Clock, PageResponse
│   ├── config/                 # Security, Redis, WebSocket/STOMP, OpenAPI, Async, Jackson, Resilience4j
│   ├── outbox/                 # Transactional outbox repository & SKIP LOCKED dispatcher
│   ├── idempotency/            # Idempotency-Key persistence & replay interceptor
│   └── web/                    # TraceId filter, structured logging MDC, rate limiting
├── auth/                       # Register, login, JWT + refresh rotation, logout, password reset
├── user/                       # Profiles, admin user/role management
├── movie/                      # Movie CRUD, cast/crew, genres, languages, search/filter/sort
├── theatre/                    # Theatres, owner/staff assignments, screens, layouts, maintenance blocks
├── show/                       # Scheduling, overlap prevention, pricing, cancellation
├── seatlock/                   # SeatLockPort, RedisSeatLockStrategy, Lua scripts, reconciler, WS events
├── booking/                    # BookingSeatSyncService, booking orchestration, state machine, pricing, reaper
├── payment/                    # Simulated gateway, idempotency, timeout, refund & retry worker
├── ticket/                     # Unique ticket codes, HMAC-signed QR, PDF (OpenPDF), atomic scan validation
├── notification/               # In-app inbox + Mailpit/SMTP email templates
├── review/                     # Verified-booking reviews & movie rating aggregates
└── analytics/                  # Admin & owner dashboards (bookings, revenue, active locks, failed payments)
```

**Module dependency rules:**
- `booking` orchestrates `seatlock` (via `SeatLockPort`), `show`, `payment`, and `ticket` through public service interfaces.
- `seatlock` never imports `payment`, `ticket`, or `review`.
- `notification`, `analytics`, and `review` react primarily to outbox/domain events (`BookingConfirmedEvent`, `BookingCancelledEvent`, `PaymentRefundedEvent`, `ShowCancelledEvent`, `SeatLockExpiredEvent`) to keep coupling low.
- `shared` never imports any feature module.

### 1.3 Role-Based Access Control (RBAC)

Both method-level (`@PreAuthorize`) **and** resource-ownership guards against `theatre_assignments` are enforced:

| Capability | `CUSTOMER` | `STAFF` | `THEATRE_OWNER` | `ADMIN` |
| --- | :---: | :---: | :---: | :---: |
| Browse movies, theatres, shows, seat maps | Yes | Yes | Yes | Yes |
| Lock seats, book, pay, cancel own booking | Yes | — | — | — |
| View own bookings, tickets, PDF, notifications | Yes | — | — | — |
| Create/manage review (verified booking only) | Yes | — | — | — |
| Scan/validate QR tickets | — | Assigned | Assigned | All |
| View live occupancy / block seat (maintenance) | — | Assigned | Assigned | All |
| CRUD theatres, screens, layouts, shows | — | — | Assigned | All |
| View theatre-level analytics | — | — | Assigned | All |
| CRUD movies & global catalog | — | — | — | Yes |
| Manage users, roles, theatre assignments | — | — | — | Yes |
| Global revenue, failed payments, active locks | — | — | — | Yes |

- **Access token:** JWT, 15 min TTL, claims: `sub` (userId), `roles`, `jti`, `iat`, `exp`.
- **Refresh token:** Opaque 256-bit random token stored SHA-256 hashed in `refresh_tokens` with rotation + reuse detection (replaying a rotated token revokes the entire `family_id`).
- **Password reset:** 256-bit random token stored SHA-256 hashed in `password_reset_tokens`, 15 min TTL, single-use; successful reset revokes all active refresh tokens for that user.

### 1.4 Real-Time Communication Architecture (WebSocket / STOMP)

- **Endpoint:** `/ws` (native WebSocket + SockJS fallback).
- **Authentication:** `StompAuthChannelInterceptor` validates JWT on `CONNECT` for authenticated subscriptions (`/user/queue/**`). Public seat-map topics allow read-only subscription.
- **Destinations:**
  - `/topic/shows/{showId}/seats` — Public delta updates:
    ```json
    {
      "eventType": "SEAT_HELD | SEAT_RELEASED | SEAT_BOOKED | SEAT_BLOCKED",
      "showId": "uuid",
      "seatIds": ["uuid-1", "uuid-2"],
      "sequence": 42,
      "occurredAt": "2026-12-28T14:00:00Z"
    }
    ```
  - `/user/queue/notifications` — Private user alerts (booking confirmed, payment failed, refund pending/completed, lock expiring in 60s, show cancelled).
- **Commit guarantee:** Seat updates are published strictly via `TransactionSynchronization.afterCommit()` (never before commit, never on rollback).
- **Resync on reconnect/gap:** Each broadcast carries a monotonic per-show `sequence` number; if a client reconnects or observes a gap, it refetches `GET /api/v1/shows/{showId}/seats`.

### 1.5 Frontend Architecture (React + Vite + JavaScript)

```text
frontend/src/
├── api/            # Axios client, single-flight 401 refresh queue interceptor, domain API modules
├── app/            # Router, RoleGuard, AuthProvider, WebSocketProvider (STOMP singleton)
├── components/     # SeatGrid, CountdownTimer, QrTicketCard, StatusBadge, ErrorBanner, Modal
├── features/
│   ├── auth/       # Login, register, forgot/reset password, profile
│   ├── movies/     # Discovery catalog, search/filter/sort, movie details, reviews
│   ├── booking/    # Interactive seat map, lock countdown, checkout, payment simulator
│   ├── tickets/    # Booking history, QR view, PDF download, cancellation
│   ├── owner/      # Theatre/screen/seat-layout editor, show scheduler, maintenance blocks
│   ├── staff/      # QR scanner/manual code input & instant validation result UI
│   └── admin/      # Movie/user management, analytics dashboards, failed payments, active locks
└── utils/          # Currency, UTC-to-local date formatting, seat-label helpers
```

**Frontend safeguards:**
- Single-flight Axios `401` interceptor queues concurrent requests behind one in-flight `/auth/refresh` call.
- Seat availability from React state is purely visual; backend errors (`409`, `503`) trigger immediate seat-map resync.
- Lock countdown timer computes remaining seconds from the server `expiresAt` minus a server-clock offset (`Date` header) — never trusts the raw browser clock.
- One `crypto.randomUUID()` `Idempotency-Key` is generated per checkout/payment attempt and reused across retries to prevent double-clicks from duplicating charges.
- `503 SEAT_LOCK_SERVICE_UNAVAILABLE` renders a clear temporary-unavailability banner with retry backoff and disables checkout submission.

### 1.6 Docker Compose Local Infrastructure

`docker-compose.yml` defines five services (no Kafka, no orchestrator):
- `postgres` (`postgres:16-alpine`) — named volume, `pg_isready` healthcheck, port `5432`
- `redis` (`redis:7-alpine`) — `redis-cli ping` healthcheck, port `6379` (no eviction policy for lock DB: `maxmemory-policy noeviction`!)
- `mailpit` (`axllent/mailpit`) — local SMTP (`1025`) + inbox UI (`8025`) for inspecting booking/reset/refund emails
- `backend` — multi-stage Java 21 Maven build, waits on healthy `postgres` + `redis`
- `frontend` — Vite dev server (dev profile) or Nginx static build (prod-like profile)

> [!TIP]
> Configure Redis with **`maxmemory-policy noeviction`** so Redis never silently evicts an active seat lock under memory pressure.

### 1.7 Coding Standards & Engineering Requirements

- **Java / Spring Boot:** Java 21 `record` DTOs (never expose JPA entities in controllers), constructor injection only, Bean Validation (`@Valid`) on all request boundaries, `BigDecimal` (`RoundingMode.HALF_UP`) for all currency math, UTC `Instant` / `TIMESTAMPTZ` everywhere, injected `java.time.Clock` bean for deterministic expiry tests.
- **Database:** Schema changes exclusively via Flyway migrations (`spring.jpa.hibernate.ddl-auto: validate`). Explicit constraint names (`pk_`, `fk_`, `uq_`, `chk_`, `idx_`).
- **Observability:** Structured JSON logs carrying `traceId`, `userId` (masked/UUID), `showId`, `bookingRef`, and `operation`. Log all Redis failures at `ERROR` with exception class and circuit state.
- **Security:** BCrypt cost 12, SHA-256 hashing for stored tokens, HMAC-SHA256 QR signatures, explicit CORS allowlist, rate limiting on auth/lock/payment endpoints, secrets via environment variables (`.env.example` committed, `.env` gitignored).
- **Frontend:** ESLint + Prettier, feature-folder encapsulation, accessible seat states (color + icon + `aria-label`), no business/price truth calculated only on client.

---

## 2. Complete Database Design

### 2.1 Entity-Relationship Overview

```mermaid
erDiagram
    USERS ||--o{ REFRESH_TOKENS : has
    USERS ||--o{ PASSWORD_RESET_TOKENS : requests
    USERS ||--o{ THEATRE_ASSIGNMENTS : assigned
    THEATRES ||--o{ THEATRE_ASSIGNMENTS : has
    THEATRES ||--o{ SCREENS : contains
    SCREENS ||--o{ SEATS : layout
    MOVIES ||--o{ SHOWS : scheduled
    SCREENS ||--o{ SHOWS : hosts
    SHOWS ||--o{ SHOW_SEATS : inventory
    SEATS ||--o{ SHOW_SEATS : maps
    USERS ||--o{ SEAT_LOCKS : holds
    SHOWS ||--o{ SEAT_LOCKS : scopes
    SEAT_LOCKS ||--o{ SHOW_SEATS : active_hold
    USERS ||--o{ BOOKINGS : places
    SHOWS ||--o{ BOOKINGS : for
    SEAT_LOCKS ||--o| BOOKINGS : converts_to
    BOOKINGS ||--o{ BOOKING_SEATS : reserves
    SHOW_SEATS ||--o{ BOOKING_SEATS : links
    BOOKINGS ||--o{ PAYMENTS : paid_by
    BOOKINGS ||--o{ TICKETS : issues
    BOOKING_SEATS ||--o| TICKETS : generates
    USERS ||--o{ REVIEWS : writes
    MOVIES ||--o{ REVIEWS : receives
    BOOKINGS ||--o{ REVIEWS : verifies
    USERS ||--o{ NOTIFICATIONS : receives
```

### 2.2 Complete PostgreSQL 16 DDL (Flyway Migration Order)

```sql
CREATE EXTENSION IF NOT EXISTS "btree_gist";

-- 1. USERS
CREATE TABLE users (
    id                UUID PRIMARY KEY,
    email             VARCHAR(255) NOT NULL,
    password_hash     VARCHAR(100) NOT NULL,
    full_name         VARCHAR(150) NOT NULL,
    phone             VARCHAR(25)  NULL,
    roles             TEXT[]       NOT NULL DEFAULT ARRAY['CUSTOMER']::TEXT[],
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'SUSPENDED', 'DELETED')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_users_roles_nonempty CHECK (cardinality(roles) > 0),
    CONSTRAINT chk_users_roles_valid CHECK (roles <@ ARRAY['CUSTOMER', 'STAFF', 'THEATRE_OWNER', 'ADMIN']::TEXT[])
);
CREATE UNIQUE INDEX uq_users_email_lower ON users (LOWER(email));

-- 2. REFRESH TOKENS
CREATE TABLE refresh_tokens (
    id                UUID PRIMARY KEY,
    user_id           UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash        CHAR(64)     NOT NULL,
    family_id         UUID         NOT NULL,
    replaced_by_id    UUID         NULL REFERENCES refresh_tokens(id),
    issued_at         TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at        TIMESTAMPTZ  NOT NULL,
    revoked_at        TIMESTAMPTZ  NULL,
    revoke_reason     VARCHAR(40)  NULL CHECK (revoke_reason IN (
                          'ROTATED', 'LOGOUT', 'PASSWORD_RESET',
                          'REUSE_DETECTED', 'ADMIN_REVOKED', 'EXPIRED'
                      )),
    ip_address        INET         NULL,
    user_agent        VARCHAR(512) NULL,
    CONSTRAINT uq_refresh_tokens_hash UNIQUE (token_hash),
    CONSTRAINT chk_refresh_expiry CHECK (expires_at > issued_at),
    CONSTRAINT chk_refresh_revoke_consistency CHECK (
        (revoked_at IS NULL AND revoke_reason IS NULL)
        OR (revoked_at IS NOT NULL AND revoke_reason IS NOT NULL)
    )
);
CREATE INDEX idx_refresh_tokens_active_user ON refresh_tokens (user_id, expires_at) WHERE revoked_at IS NULL;
CREATE INDEX idx_refresh_tokens_family ON refresh_tokens (family_id);

-- 3. PASSWORD RESET TOKENS
CREATE TABLE password_reset_tokens (
    id                UUID PRIMARY KEY,
    user_id           UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    token_hash        CHAR(64)     NOT NULL,
    expires_at        TIMESTAMPTZ  NOT NULL,
    consumed_at       TIMESTAMPTZ  NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_password_reset_hash UNIQUE (token_hash),
    CONSTRAINT chk_password_reset_expiry CHECK (expires_at > created_at)
);
CREATE INDEX idx_password_reset_active_user ON password_reset_tokens (user_id, expires_at) WHERE consumed_at IS NULL;

-- 4. THEATRES
CREATE TABLE theatres (
    id                UUID PRIMARY KEY,
    name              VARCHAR(200) NOT NULL,
    city              VARCHAR(100) NOT NULL,
    state             VARCHAR(100) NOT NULL,
    address_line      VARCHAR(300) NOT NULL,
    postal_code       VARCHAR(20)  NOT NULL,
    timezone          VARCHAR(64)  NOT NULL DEFAULT 'Asia/Kolkata',
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'INACTIVE')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_theatres_city_status ON theatres (LOWER(city), status);

-- 5. THEATRE ASSIGNMENTS (owner & staff scoping)
CREATE TABLE theatre_assignments (
    id                UUID PRIMARY KEY,
    theatre_id        UUID        NOT NULL REFERENCES theatres(id) ON DELETE CASCADE,
    user_id           UUID        NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    assignment_role   VARCHAR(20) NOT NULL CHECK (assignment_role IN ('THEATRE_OWNER', 'STAFF')),
    assigned_by       UUID        NULL REFERENCES users(id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_theatre_assignment UNIQUE (theatre_id, user_id, assignment_role)
);
CREATE INDEX idx_theatre_assignments_user ON theatre_assignments (user_id);

-- 6. SCREENS
CREATE TABLE screens (
    id                UUID PRIMARY KEY,
    theatre_id        UUID         NOT NULL REFERENCES theatres(id) ON DELETE RESTRICT,
    name              VARCHAR(100) NOT NULL,
    total_rows        SMALLINT     NOT NULL CHECK (total_rows > 0),
    total_cols        SMALLINT     NOT NULL CHECK (total_cols > 0),
    capacity          SMALLINT     NOT NULL CHECK (capacity >= 0),
    status            VARCHAR(20)  NOT NULL DEFAULT 'ACTIVE' CHECK (status IN ('ACTIVE', 'MAINTENANCE', 'INACTIVE')),
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_screens_theatre_name UNIQUE (theatre_id, name)
);

-- 7. SEATS (physical layout per screen)
CREATE TABLE seats (
    id                UUID PRIMARY KEY,
    screen_id         UUID        NOT NULL REFERENCES screens(id) ON DELETE RESTRICT,
    row_label         VARCHAR(8)  NOT NULL,
    seat_number       SMALLINT    NOT NULL CHECK (seat_number > 0),
    grid_row          SMALLINT    NOT NULL CHECK (grid_row >= 0),
    grid_col          SMALLINT    NOT NULL CHECK (grid_col >= 0),
    category          VARCHAR(20) NOT NULL CHECK (category IN ('REGULAR', 'PREMIUM', 'RECLINER')),
    is_blocked        BOOLEAN     NOT NULL DEFAULT FALSE,
    block_reason      VARCHAR(200) NULL,
    CONSTRAINT uq_seats_screen_label UNIQUE (screen_id, row_label, seat_number),
    CONSTRAINT uq_seats_screen_grid UNIQUE (screen_id, grid_row, grid_col)
);

-- 8. MOVIES
CREATE TABLE movies (
    id                UUID PRIMARY KEY,
    title             VARCHAR(250)  NOT NULL,
    description       TEXT          NOT NULL,
    poster_url        VARCHAR(500)  NULL,
    trailer_url       VARCHAR(500)  NULL,
    genres            TEXT[]        NOT NULL DEFAULT ARRAY[]::TEXT[],
    languages         TEXT[]        NOT NULL DEFAULT ARRAY[]::TEXT[],
    duration_minutes  SMALLINT      NOT NULL CHECK (duration_minutes BETWEEN 15 AND 480),
    release_date      DATE          NOT NULL,
    age_rating        VARCHAR(16)   NOT NULL,
    cast_crew         JSONB         NOT NULL DEFAULT '[]'::JSONB,
    status            VARCHAR(20)   NOT NULL CHECK (status IN ('UPCOMING', 'NOW_SHOWING', 'ENDED')),
    avg_rating        NUMERIC(3, 2) NOT NULL DEFAULT 0.00 CHECK (avg_rating BETWEEN 0 AND 5),
    review_count      INTEGER       NOT NULL DEFAULT 0 CHECK (review_count >= 0),
    created_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ   NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_movies_status_release ON movies (status, release_date DESC);
CREATE INDEX idx_movies_genres_gin ON movies USING GIN (genres);
CREATE INDEX idx_movies_languages_gin ON movies USING GIN (languages);

-- 9. SHOWS (database-enforced overlap prevention)
CREATE TABLE shows (
    id                UUID PRIMARY KEY,
    movie_id          UUID        NOT NULL REFERENCES movies(id) ON DELETE RESTRICT,
    screen_id         UUID        NOT NULL REFERENCES screens(id) ON DELETE RESTRICT,
    language          VARCHAR(40) NOT NULL,
    format            VARCHAR(30) NOT NULL DEFAULT '2D',
    start_time        TIMESTAMPTZ NOT NULL,
    end_time          TIMESTAMPTZ NOT NULL,
    base_pricing      JSONB       NOT NULL, -- {"REGULAR":200.00,"PREMIUM":320.00,"RECLINER":500.00}
    status            VARCHAR(20) NOT NULL DEFAULT 'SCHEDULED' CHECK (status IN ('SCHEDULED', 'CANCELLED', 'COMPLETED')),
    seat_event_seq    BIGINT      NOT NULL DEFAULT 0, -- Monotonic WebSocket sequence counter
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_shows_time_order CHECK (end_time > start_time),
    CONSTRAINT excl_shows_no_overlap EXCLUDE USING gist (
        screen_id WITH =,
        tstzrange(start_time, end_time + interval '15 minutes', '[)') WITH &&
    ) WHERE (status <> 'CANCELLED')
);
CREATE INDEX idx_shows_movie_start ON shows (movie_id, start_time) WHERE status = 'SCHEDULED';
CREATE INDEX idx_shows_screen_start ON shows (screen_id, start_time);

-- 10. SEAT LOCKS (authoritative lease header; v1 strictly REDIS_AND_DB)
CREATE TABLE seat_locks (
    id                UUID PRIMARY KEY,
    show_id           UUID        NOT NULL REFERENCES shows(id) ON DELETE RESTRICT,
    user_id           UUID        NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    token_hash        CHAR(64)    NOT NULL,
    seat_ids          UUID[]      NOT NULL,  -- Always sorted ascending
    seat_count        SMALLINT    NOT NULL,
    status            VARCHAR(20) NOT NULL CHECK (status IN ('ACTIVE', 'CONSUMED', 'RELEASED', 'EXPIRED')),
    lock_source       VARCHAR(20) NOT NULL DEFAULT 'REDIS_AND_DB' CHECK (lock_source = 'REDIS_AND_DB'),
                                             -- Extensible in future migrations to add 'DB_FALLBACK'
    acquired_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at        TIMESTAMPTZ NOT NULL,  -- acquired_at + 300s
    released_at       TIMESTAMPTZ NULL,
    release_reason    VARCHAR(40) NULL CHECK (release_reason IN (
                          'USER_RELEASED', 'BOOKING_CONFIRMED', 'TTL_EXPIRED',
                          'BOOKING_CANCELLED', 'SHOW_CANCELLED', 'COMPENSATION'
                      )),
    version           BIGINT      NOT NULL DEFAULT 0,
    CONSTRAINT uq_seat_locks_token_hash UNIQUE (token_hash),
    CONSTRAINT chk_seat_locks_count CHECK (
        seat_count > 0 AND seat_count <= 10 AND cardinality(seat_ids) = seat_count
    ),
    CONSTRAINT chk_seat_locks_expiry CHECK (expires_at > acquired_at),
    CONSTRAINT chk_seat_locks_release_state CHECK (
        (status = 'ACTIVE' AND released_at IS NULL AND release_reason IS NULL)
        OR (status <> 'ACTIVE' AND released_at IS NOT NULL AND release_reason IS NOT NULL)
    )
);
CREATE INDEX idx_seat_locks_active_expiry ON seat_locks (expires_at) WHERE status = 'ACTIVE';
CREATE INDEX idx_seat_locks_show_user_active ON seat_locks (show_id, user_id) WHERE status = 'ACTIVE';

-- 11. BOOKINGS
CREATE TABLE bookings (
    id                UUID PRIMARY KEY,
    booking_ref       VARCHAR(32)    NOT NULL,
    user_id           UUID           NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    show_id           UUID           NOT NULL REFERENCES shows(id) ON DELETE RESTRICT,
    seat_lock_id      UUID           NOT NULL REFERENCES seat_locks(id) ON DELETE RESTRICT,
    status            VARCHAR(20)    NOT NULL CHECK (status IN (
                          'PENDING_PAYMENT', 'PAYMENT_FAILED', 'CONFIRMED', 'EXPIRED', 'CANCELLED'
                      )),
    subtotal          NUMERIC(10, 2) NOT NULL CHECK (subtotal >= 0),
    convenience_fee   NUMERIC(10, 2) NOT NULL CHECK (convenience_fee >= 0),
    tax_amount        NUMERIC(10, 2) NOT NULL CHECK (tax_amount >= 0),
    total_amount      NUMERIC(10, 2) NOT NULL CHECK (total_amount >= 0),
    currency          CHAR(3)        NOT NULL DEFAULT 'INR',
    expires_at        TIMESTAMPTZ    NOT NULL, -- Mirrors seat_locks.expires_at
    confirmed_at      TIMESTAMPTZ    NULL,
    cancelled_at      TIMESTAMPTZ    NULL,
    cancellation_reason VARCHAR(200) NULL,
    version           BIGINT         NOT NULL DEFAULT 0,
    created_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_bookings_ref UNIQUE (booking_ref),
    CONSTRAINT uq_bookings_seat_lock UNIQUE (seat_lock_id),
    CONSTRAINT chk_bookings_total CHECK (total_amount = subtotal + convenience_fee + tax_amount)
);
CREATE INDEX idx_bookings_user_created ON bookings (user_id, created_at DESC);
CREATE INDEX idx_bookings_pending_expiry ON bookings (expires_at)
    WHERE status IN ('PENDING_PAYMENT', 'PAYMENT_FAILED');
CREATE INDEX idx_bookings_show_status ON bookings (show_id, status);

-- 12. SHOW SEATS (materialized per-show seat inventory)
CREATE TABLE show_seats (
    id                UUID PRIMARY KEY,
    show_id           UUID           NOT NULL REFERENCES shows(id) ON DELETE RESTRICT,
    seat_id           UUID           NOT NULL REFERENCES seats(id) ON DELETE RESTRICT,
    category          VARCHAR(20)    NOT NULL,
    price             NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    status            VARCHAR(20)    NOT NULL CHECK (status IN ('AVAILABLE', 'HELD', 'BOOKED', 'BLOCKED')),
    active_lock_id    UUID           NULL REFERENCES seat_locks(id) ON DELETE SET NULL,
    held_by_user_id   UUID           NULL REFERENCES users(id) ON DELETE SET NULL,
    hold_token_hash   CHAR(64)       NULL,
    hold_expires_at   TIMESTAMPTZ    NULL,
    booking_id        UUID           NULL REFERENCES bookings(id) ON DELETE SET NULL,
    version           BIGINT         NOT NULL DEFAULT 0,
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_show_seats_show_seat UNIQUE (show_id, seat_id),
    CONSTRAINT chk_show_seats_available CHECK (
        status <> 'AVAILABLE'
        OR (active_lock_id IS NULL AND held_by_user_id IS NULL
            AND hold_token_hash IS NULL AND hold_expires_at IS NULL AND booking_id IS NULL)
    ),
    CONSTRAINT chk_show_seats_held CHECK (
        status <> 'HELD'
        OR (active_lock_id IS NOT NULL AND held_by_user_id IS NOT NULL
            AND hold_token_hash IS NOT NULL AND hold_expires_at IS NOT NULL)
    ),
    CONSTRAINT chk_show_seats_booked CHECK (
        status <> 'BOOKED'
        OR (booking_id IS NOT NULL AND active_lock_id IS NULL
            AND hold_token_hash IS NULL AND hold_expires_at IS NULL)
    )
);
CREATE INDEX idx_show_seats_show_status ON show_seats (show_id, status);
CREATE INDEX idx_show_seats_held_expiry ON show_seats (hold_expires_at) WHERE status = 'HELD';

-- 13. BOOKING SEATS (bridge table + storage-engine double-booking safeguard)
CREATE TABLE booking_seats (
    id                UUID PRIMARY KEY,
    booking_id        UUID           NOT NULL REFERENCES bookings(id) ON DELETE RESTRICT,
    show_seat_id      UUID           NOT NULL REFERENCES show_seats(id) ON DELETE RESTRICT,
    seat_label        VARCHAR(16)    NOT NULL,
    category          VARCHAR(20)    NOT NULL,
    price             NUMERIC(10, 2) NOT NULL CHECK (price >= 0),
    status            VARCHAR(20)    NOT NULL CHECK (status IN ('HELD', 'CONFIRMED', 'RELEASED', 'CANCELLED')),
    updated_at        TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_booking_seats_booking_seat UNIQUE (booking_id, show_seat_id)
);
CREATE UNIQUE INDEX uq_active_show_seat
    ON booking_seats (show_seat_id)
    WHERE status IN ('HELD', 'CONFIRMED');

-- 14. PAYMENTS
CREATE TABLE payments (
    id                      UUID PRIMARY KEY,
    booking_id              UUID           NOT NULL REFERENCES bookings(id) ON DELETE RESTRICT,
    idempotency_key         VARCHAR(128)   NOT NULL,
    gateway_txn_id          VARCHAR(128)   NULL,
    amount                  NUMERIC(10, 2) NOT NULL CHECK (amount >= 0),
    currency                CHAR(3)        NOT NULL DEFAULT 'INR',
    simulated_method        VARCHAR(30)    NOT NULL DEFAULT 'SIM_UPI',
    status                  VARCHAR(25)    NOT NULL CHECK (status IN (
                                'INITIATED', 'SUCCEEDED', 'FAILED', 'TIMED_OUT',
                                'REFUND_PENDING', 'REFUNDED', 'REFUND_FAILED'
                            )),
    failure_reason          VARCHAR(250)   NULL,
    refund_reason           VARCHAR(60)    NULL CHECK (refund_reason IN (
                                'LOCK_EXPIRED_BEFORE_CONFIRMATION',
                                'SEAT_OWNERSHIP_LOST',
                                'REDIS_UNAVAILABLE_DURING_CONFIRMATION',
                                'BOOKING_ALREADY_CANCELLED',
                                'DUPLICATE_OR_LATE_PAYMENT',
                                'USER_CANCELLED',
                                'SHOW_CANCELLED'
                            )),
    refund_idempotency_key  VARCHAR(128)   NULL,
    refund_txn_id           VARCHAR(128)   NULL,
    refund_attempts         SMALLINT       NOT NULL DEFAULT 0,
    next_retry_at           TIMESTAMPTZ    NULL,
    requires_manual_review  BOOLEAN        NOT NULL DEFAULT FALSE,
    initiated_at            TIMESTAMPTZ    NOT NULL DEFAULT NOW(),
    timeout_at              TIMESTAMPTZ    NOT NULL,
    completed_at            TIMESTAMPTZ    NULL,
    refunded_at             TIMESTAMPTZ    NULL,
    version                 BIGINT         NOT NULL DEFAULT 0,
    CONSTRAINT uq_payments_idempotency UNIQUE (idempotency_key),
    CONSTRAINT uq_payments_gateway_txn UNIQUE (gateway_txn_id),
    CONSTRAINT uq_payments_refund_key UNIQUE (refund_idempotency_key)
);
CREATE INDEX idx_payments_booking ON payments (booking_id);
CREATE INDEX idx_payments_refund_queue ON payments (next_retry_at)
    WHERE status = 'REFUND_PENDING' OR (status = 'REFUND_FAILED' AND requires_manual_review = FALSE);
CREATE INDEX idx_payments_stale_initiated ON payments (timeout_at) WHERE status = 'INITIATED';
CREATE INDEX idx_payments_manual_review ON payments (completed_at DESC) WHERE requires_manual_review = TRUE;

-- 15. TICKETS
CREATE TABLE tickets (
    id                UUID PRIMARY KEY,
    ticket_code       VARCHAR(40) NOT NULL,
    booking_id        UUID        NOT NULL REFERENCES bookings(id) ON DELETE RESTRICT,
    booking_seat_id   UUID        NOT NULL REFERENCES booking_seats(id) ON DELETE RESTRICT,
    show_id           UUID        NOT NULL REFERENCES shows(id) ON DELETE RESTRICT,
    qr_payload_hash   CHAR(64)    NOT NULL,
    status            VARCHAR(20) NOT NULL CHECK (status IN ('VALID', 'USED', 'CANCELLED')),
    used_at           TIMESTAMPTZ NULL,
    validated_by      UUID        NULL REFERENCES users(id),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_tickets_code UNIQUE (ticket_code),
    CONSTRAINT uq_tickets_booking_seat UNIQUE (booking_seat_id),
    CONSTRAINT uq_tickets_qr_hash UNIQUE (qr_payload_hash),
    CONSTRAINT chk_tickets_used_consistency CHECK (
        (status = 'USED' AND used_at IS NOT NULL AND validated_by IS NOT NULL)
        OR (status <> 'USED' AND used_at IS NULL)
    )
);
CREATE INDEX idx_tickets_booking ON tickets (booking_id);
CREATE INDEX idx_tickets_show_status ON tickets (show_id, status);

-- 16. REVIEWS (verified bookings only)
CREATE TABLE reviews (
    id                UUID PRIMARY KEY,
    user_id           UUID        NOT NULL REFERENCES users(id) ON DELETE RESTRICT,
    movie_id          UUID        NOT NULL REFERENCES movies(id) ON DELETE RESTRICT,
    booking_id        UUID        NOT NULL REFERENCES bookings(id) ON DELETE RESTRICT,
    rating            SMALLINT    NOT NULL CHECK (rating BETWEEN 1 AND 5),
    comment           TEXT        NULL,
    status            VARCHAR(20) NOT NULL DEFAULT 'VISIBLE' CHECK (status IN ('VISIBLE', 'HIDDEN')),
    created_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at        TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT uq_reviews_user_movie UNIQUE (user_id, movie_id)
);
CREATE INDEX idx_reviews_movie_visible ON reviews (movie_id, created_at DESC) WHERE status = 'VISIBLE';

-- 17. NOTIFICATIONS
CREATE TABLE notifications (
    id                UUID PRIMARY KEY,
    user_id           UUID         NOT NULL REFERENCES users(id) ON DELETE CASCADE,
    type              VARCHAR(50)  NOT NULL,
    title             VARCHAR(150) NOT NULL,
    body              TEXT         NOT NULL,
    metadata          JSONB        NOT NULL DEFAULT '{}'::JSONB,
    read_at           TIMESTAMPTZ  NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW()
);
CREATE INDEX idx_notifications_user_unread ON notifications (user_id, created_at DESC) WHERE read_at IS NULL;

-- 18. IDEMPOTENCY KEYS (generic replay guard for POST endpoints)
CREATE TABLE idempotency_keys (
    id                UUID PRIMARY KEY,
    scope             VARCHAR(60)  NOT NULL,  -- e.g. 'CREATE_BOOKING', 'INITIATE_PAYMENT'
    idempotency_key   VARCHAR(128) NOT NULL,
    user_id           UUID         NULL REFERENCES users(id) ON DELETE CASCADE,
    request_hash      CHAR(64)     NOT NULL,
    response_status   SMALLINT     NULL,
    response_body     JSONB        NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    expires_at        TIMESTAMPTZ  NOT NULL,
    CONSTRAINT uq_idempotency_scope_key UNIQUE (scope, idempotency_key)
);
CREATE INDEX idx_idempotency_expiry ON idempotency_keys (expires_at);

-- 19. OUTBOX EVENTS (reliable async email, notification & analytics dispatch)
CREATE TABLE outbox_events (
    id                UUID PRIMARY KEY,
    aggregate_type    VARCHAR(40)  NOT NULL,
    aggregate_id      UUID         NOT NULL,
    event_type        VARCHAR(60)  NOT NULL,
    payload           JSONB        NOT NULL,
    status            VARCHAR(20)  NOT NULL DEFAULT 'PENDING' CHECK (status IN (
                          'PENDING', 'PROCESSING', 'PUBLISHED', 'FAILED'
                      )),
    attempt_count     SMALLINT     NOT NULL DEFAULT 0,
    max_attempts      SMALLINT     NOT NULL DEFAULT 5,
    next_attempt_at   TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    locked_by         VARCHAR(100) NULL,
    locked_at         TIMESTAMPTZ  NULL,
    last_error        TEXT         NULL,
    created_at        TIMESTAMPTZ  NOT NULL DEFAULT NOW(),
    published_at      TIMESTAMPTZ  NULL,
    CONSTRAINT chk_outbox_published_at CHECK (
        (status = 'PUBLISHED' AND published_at IS NOT NULL)
        OR (status <> 'PUBLISHED' AND published_at IS NULL)
    )
);
CREATE INDEX idx_outbox_pending_dispatch ON outbox_events (next_attempt_at, created_at)
    WHERE status IN ('PENDING', 'FAILED');
CREATE INDEX idx_outbox_stale_processing ON outbox_events (locked_at) WHERE status = 'PROCESSING';
```

### 2.3 Synchronization Contract: `seat_locks`, `show_seats`, `booking_seats`, `bookings`

**Single write authority:** `BookingSeatSyncService` mutates these four tables together inside one `@Transactional` boundary using strict canonical lock order:
`bookings` → `seat_locks` → `show_seats` (**sorted ascending by `seat_id`**) → `booking_seats`.

| Transition / Event | `seat_locks` | `show_seats` | `booking_seats` | `bookings` |
| --- | --- | --- | --- | --- |
| Acquire seat lock | `ACTIVE` | `HELD` (lock & expiry set) | *(none)* | *(none)* |
| Create booking | `ACTIVE` | `HELD` (`booking_id` linked) | `HELD` | `PENDING_PAYMENT` |
| Payment succeeds (valid lock) | `CONSUMED` (`BOOKING_CONFIRMED`) | `BOOKED` (`booking_id` kept; hold cleared) | `CONFIRMED` | `CONFIRMED` |
| Payment fails (lock valid) | `ACTIVE` | `HELD` (unchanged) | `HELD` | `PAYMENT_FAILED` |
| User releases lock (no booking) | `RELEASED` (`USER_RELEASED`) | `AVAILABLE` (cleared) | *(none)* | *(none)* |
| TTL expiry (reaper) | `EXPIRED` (`TTL_EXPIRED`) | `AVAILABLE` (cleared) | `RELEASED` | `EXPIRED` |
| Cancel `PENDING_PAYMENT` | `RELEASED` (`BOOKING_CANCELLED`) | `AVAILABLE` (cleared) | `CANCELLED` | `CANCELLED` |
| Cancel `CONFIRMED` / show cancelled | *(already `CONSUMED`)* | `AVAILABLE` (cleared) | `CANCELLED` | `CANCELLED` |

**Drift-audit SQL query** (runs every 5 min; expected rows = `0`):
```sql
SELECT ss.id, ss.show_id, ss.status AS show_seat_status,
       bs.id AS booking_seat_id, bs.status AS booking_seat_status
FROM show_seats ss
LEFT JOIN booking_seats bs
       ON bs.show_seat_id = ss.id AND bs.status IN ('HELD', 'CONFIRMED')
WHERE (ss.status = 'BOOKED'    AND COALESCE(bs.status, '') <> 'CONFIRMED')
   OR (ss.status = 'AVAILABLE' AND bs.id IS NOT NULL)
   OR (ss.status = 'HELD'      AND bs.status = 'CONFIRMED')
   OR (ss.status = 'HELD'      AND ss.booking_id IS NOT NULL AND bs.id IS NULL);
```

---

## 3. Complete API Specification (`/api/v1`)

### 3.1 REST Endpoints

| Module | Method & Path | Auth / Guard | Key Request / Headers | Success | Key Errors |
| --- | --- | --- | --- | --- | --- |
| Auth | `POST /auth/register` | Public | email, password, fullName | `201` User + tokens | `400`, `409` |
| Auth | `POST /auth/login` | Public | email, password | `200` access JWT + refresh | `401`, `429` |
| Auth | `POST /auth/refresh` | Refresh token | Cookie/body refresh token | `200` rotated pair | `401` (reuse revokes family) |
| Auth | `POST /auth/logout` | Authenticated | Current refresh token | `204` | `401` |
| Auth | `POST /auth/forgot-password` | Public | email | `202` (always uniform) | `429` |
| Auth | `POST /auth/reset-password` | Public | token, newPassword | `204` | `400`, `410` |
| Users | `GET /users/me` | Authenticated | — | `200` profile | `401` |
| Users | `PATCH /users/me` | Authenticated | fullName, phone | `200` updated profile | `400`, `401` |
| Users | `GET /admin/users` | `ADMIN` | page, q, role | `200` paged users | `403` |
| Users | `PATCH /admin/users/{id}/roles` | `ADMIN` | roles, status | `200` user | `403`, `404` |
| Movies | `GET /movies` | Public | q, genre, lang, status, sort, page | `200` paged movies | — |
| Movies | `GET /movies/{id}` | Public | — | `200` movie + rating | `404` |
| Movies | `POST /admin/movies` | `ADMIN` | Movie DTO | `201` | `400`, `403` |
| Movies | `PATCH /admin/movies/{id}` | `ADMIN` | Partial Movie DTO | `200` | `403`, `404` |
| Movies | `DELETE /admin/movies/{id}` | `ADMIN` | — | `204` | `403`, `409` (active shows) |
| Theatres | `GET /theatres` | Public | city, page | `200` paged theatres | — |
| Theatres | `GET /theatres/{id}` | Public | — | `200` theatre + screens | `404` |
| Theatres | `POST /admin/theatres/{id}/assignments` | `ADMIN` | userId, assignmentRole | `201` | `403`, `409` |
| Theatres | `POST /owner/theatres` | `OWNER`, `ADMIN` | Theatre DTO | `201` | `400`, `403` |
| Theatres | `PATCH /owner/theatres/{id}` | Assigned `OWNER` / `ADMIN` | Theatre DTO | `200` | `403`, `404` |
| Theatres | `POST /owner/theatres/{id}/screens` | Assigned `OWNER` / `ADMIN` | Screen DTO | `201` | `403`, `409` |
| Theatres | `PUT /owner/screens/{id}/layout` | Assigned `OWNER` / `ADMIN` | Seats layout grid | `200` | `403`, `409` (active shows) |
| Theatres | `PATCH /owner/seats/{id}/block` | Assigned `STAFF`/`OWNER`/`ADMIN` | isBlocked, reason | `200` | `403`, `409` (booked/held) |
| Shows | `GET /shows` | Public | movieId, city, theatreId, date | `200` shows | — |
| Shows | `GET /shows/{id}` | Public | — | `200` show details | `404` |
| Shows | `POST /owner/shows` | Assigned `OWNER` / `ADMIN` | movieId, screenId, start/end, pricing | `201` (materializes `show_seats`) | `403`, `409 SHOW_OVERLAP` |
| Shows | `PATCH /owner/shows/{id}` | Assigned `OWNER` / `ADMIN` | pricing / times | `200` | `403`, `409` |
| Shows | `POST /owner/shows/{id}/cancel` | Assigned `OWNER` / `ADMIN` | reason | `200` (triggers refunds) | `403`, `409` |
| Seat Locks | `GET /shows/{id}/seats` | Public | — | `200` seat grid + `sequence` | `404` |
| Seat Locks | `POST /shows/{id}/locks` | `CUSTOMER` | `seatIds[]` (1–10) | `201` `lockToken`, `expiresAt` | `409 SEAT_ALREADY_LOCKED`, `503` |
| Seat Locks | `DELETE /shows/{id}/locks/{lockToken}` | `CUSTOMER` (owner) | — | `204` | `403 LOCK_OWNERSHIP_INVALID`, `404`, `503` |
| Bookings | `POST /bookings` | `CUSTOMER` | `lockToken`; `Idempotency-Key` | `201` `bookingRef`, breakdown | `409 LOCK_EXPIRED`, `503` |
| Bookings | `GET /bookings/me` | `CUSTOMER` | status, page | `200` paged bookings | `401` |
| Bookings | `GET /bookings/{ref}` | Owner / `ADMIN` | — | `200` booking + seats + payment | `403`, `404` |
| Bookings | `POST /bookings/{ref}/cancel` | Owner / `ADMIN` | reason | `200` cancelled (+ refund) | `403`, `409` |
| Payments | `POST /bookings/{ref}/payments` | `CUSTOMER` (owner) | `simulatedOutcome`, `method`; `Idempotency-Key` | `200` / `202` | `409 LOCK_EXPIRED`, `503`, `504` |
| Payments | `POST /payments/webhook` | Signed simulator | `X-Webhook-Signature`, `gatewayTxnId` | `200` idempotent ack | `401`, `409` |
| Payments | `GET /payments/{id}` | Owner / `ADMIN` | — | `200` payment + refund status | `403`, `404` |
| Tickets | `GET /bookings/{ref}/tickets` | Owner / `ADMIN` | — | `200` tickets + QR payload | `403`, `404` |
| Tickets | `GET /tickets/{code}/pdf` | Owner / `ADMIN` | — | `200 application/pdf` | `403`, `404` |
| Tickets | `POST /staff/tickets/validate` | Assigned `STAFF`/`OWNER`/`ADMIN` | `qrPayload` or `ticketCode`, `showId` | `200` `VALID` | `403`, `409 TICKET_ALREADY_USED` |
| Reviews | `GET /movies/{id}/reviews` | Public | page, sort | `200` paged reviews | `404` |
| Reviews | `POST /movies/{id}/reviews` | `CUSTOMER` (verified) | bookingRef, rating, comment | `201` | `403`, `409` |
| Reviews | `PATCH /reviews/{id}` | Author | rating, comment | `200` | `403`, `404` |
| Reviews | `DELETE /reviews/{id}` | Author / `ADMIN` | — | `204` | `403`, `404` |
| Notifications | `GET /notifications/me` | Authenticated | unreadOnly, page | `200` paged | `401` |
| Notifications | `PATCH /notifications/{id}/read` | Owner | — | `204` | `404` |
| Notifications | `PATCH /notifications/read-all` | Authenticated | — | `204` | `401` |
| Analytics | `GET /admin/analytics/overview` | `ADMIN` | from, to | `200` KPIs & top movies | `403` |
| Analytics | `GET /admin/analytics/active-locks` | `ADMIN` | showId | `200` active locks | `403` |
| Analytics | `GET /admin/analytics/failed-payments` | `ADMIN` | manualReviewOnly | `200` paged payments | `403` |
| Analytics | `POST /admin/payments/{id}/retry-refund` | `ADMIN` | — | `202` queued retry | `403`, `409` |
| Analytics | `GET /owner/analytics/theatres/{id}` | Assigned `OWNER` / `ADMIN` | from, to | `200` revenue & occupancy | `403` |

### 3.2 RFC 7807 `ProblemDetail` Error Code Catalog

Every error returns `{type, title, status, code, detail, traceId, timestamp, details}`.

| `code` | HTTP | Retryable | Meaning |
| --- | :---: | :---: | --- |
| `VALIDATION_FAILED` | `400` | No | DTO validation failed (`details` lists fields) |
| `INVALID_CREDENTIALS` / `TOKEN_EXPIRED` | `401` | No | Bad login or expired/revoked JWT |
| `ACCESS_DENIED` / `LOCK_OWNERSHIP_INVALID` | `403` | No | Missing role or wrong user/theatre owner |
| `RESOURCE_NOT_FOUND` | `404` | No | Entity does not exist |
| `SEAT_ALREADY_LOCKED` / `SEAT_UNAVAILABLE` | `409` | No | Conflicting `seatIds` returned in `details` |
| `LOCK_EXPIRED` | `409` | No | Hold expired before booking/payment confirmation |
| `INVALID_STATE_TRANSITION` | `409` | No | Disallowed booking/payment state change |
| `SHOW_OVERLAP` | `409` | No | `EXCLUDE USING gist` rejected overlapping show |
| `IDEMPOTENCY_CONFLICT` | `409` | No | Same `Idempotency-Key` reused with different payload |
| `TICKET_ALREADY_USED` | `409` | No | Duplicate scan (`usedAt` returned in `details`) |
| `RATE_LIMIT_EXCEEDED` | `429` | Yes | Too many requests |
| `SEAT_LOCK_SERVICE_UNAVAILABLE` | `503` | Yes | Redis unavailable (strict fail-closed policy) |
| `PAYMENT_GATEWAY_TIMEOUT` | `504` | Safe retry | Simulated gateway timed out; same `Idempotency-Key` |

---

## 4. Booking, Payment & Transaction Workflows

### 4.1 Explicit Booking State Machine

```mermaid
stateDiagram-v2
    [*] --> PENDING_PAYMENT: Valid lock converted to booking
    PENDING_PAYMENT --> CONFIRMED: Payment succeeded & all checks pass
    PENDING_PAYMENT --> PAYMENT_FAILED: Payment declined or timed out
    PAYMENT_FAILED --> PENDING_PAYMENT: Retry within remaining lock TTL
    PAYMENT_FAILED --> EXPIRED: Lock TTL elapsed
    PENDING_PAYMENT --> EXPIRED: Lock TTL elapsed (reaper / late payment)
    PENDING_PAYMENT --> CANCELLED: User cancels before payment
    CONFIRMED --> CANCELLED: User cancels (before cutoff) or Show cancelled
    EXPIRED --> [*]
    CANCELLED --> [*]
```

### 4.2 Explicit Payment State Machine

```mermaid
stateDiagram-v2
    [*] --> INITIATED: Created idempotently before gateway call
    INITIATED --> SUCCEEDED: Gateway approves
    INITIATED --> FAILED: Gateway declines
    INITIATED --> TIMED_OUT: Gateway exceeds timeout
    SUCCEEDED --> REFUND_PENDING: Expired/lost lock, Redis outage, cancel, or duplicate charge
    REFUND_PENDING --> REFUNDED: Refund simulation succeeds
    REFUND_PENDING --> REFUND_FAILED: Refund simulation fails
    REFUND_FAILED --> REFUND_PENDING: Automated backoff retry or admin retry
    FAILED --> [*]
    TIMED_OUT --> [*]
    REFUNDED --> [*]
```

Both state machines are enforced in domain services via immutable `EnumMap<Status, Set<Status>>` transition maps.

### 4.3 Two-Phase Seat Lock, Booking & Payment Sequence

```mermaid
sequenceDiagram
    actor U as Customer
    participant API as CineBook API
    participant R as Redis (Lua)
    participant DB as PostgreSQL
    participant PGW as Payment Simulator
    participant WS as STOMP Broker

    U->>API: POST /shows/{id}/locks (seatIds)
    API->>R: EVAL acquire_seats.lua (PROVISIONAL, EX 30)
    alt Redis unavailable
        API-->>U: 503 SEAT_LOCK_SERVICE_UNAVAILABLE
    else Seat conflict
        API-->>U: 409 SEAT_ALREADY_LOCKED
    else Provisional OK
        API->>DB: TX: insert seat_locks + FOR UPDATE show_seats -> HELD
        alt DB conflict / error
            API->>R: EVAL release_seats.lua (compensation)
            API-->>U: 409 / 503
        else DB committed
            API->>R: EVAL confirm_seats.lua (ACTIVE, EX remaining)
            API-->>WS: afterCommit: SEAT_HELD
            API-->>U: 201 Created (lockToken, expiresAt)
        end
    end

    U->>API: POST /bookings (lockToken, Idempotency-Key)
    API->>R: Verify live Redis lock key & ownership
    API->>DB: TX: lock seat_locks + show_seats -> verify ACTIVE & unexpired -> Booking=PENDING_PAYMENT + booking_seats=HELD
    API-->>U: 201 Created (bookingRef, totalAmount)

    U->>API: POST /bookings/{ref}/payments (Idempotency-Key)
    API->>R: Verify live Redis lock key & ownership (fail-closed 503 if Redis down)
    API->>DB: TX1: idempotency check + verify unexpired -> Payment=INITIATED
    API->>PGW: Simulate charge (OUTSIDE DB transaction)
    PGW-->>API: SUCCEEDED (gatewayTxnId)
    API->>R: Recheck live Redis lock state
    API->>DB: TX2: Record Payment=SUCCEEDED; lock booking -> seat_locks -> show_seats -> booking_seats
    alt Redis OK & all 5 DB checks pass
        API->>DB: Booking=CONFIRMED, seat_locks=CONSUMED, show_seats=BOOKED, booking_seats=CONFIRMED, issue Tickets, write outbox_events
        API->>R: afterCommit: EVAL release_seats.lua
        API-->>WS: afterCommit: SEAT_BOOKED
        API-->>U: 200 OK (CONFIRMED + tickets)
    else Lock expired OR lost ownership OR Redis unavailable at TX2
        API->>DB: Payment=REFUND_PENDING (exact refund_reason), Booking=EXPIRED (if still pending), write outbox_events
        API-->>WS: afterCommit: SEAT_RELEASED (if held seats released)
        API-->>U: 409 LOCK_EXPIRED / 503 (auto-refund initiated)
    end
```

### 4.4 The 5 Mandatory Confirmation Checks (Inside `TX2`)
A succeeded payment confirms a booking **only if** Redis confirms the live lock **and** all five PostgreSQL checks pass:
1. `bookings.status IN ('PENDING_PAYMENT', 'PAYMENT_FAILED')` and `bookings.expires_at > NOW()`.
2. `seat_locks.status == 'ACTIVE'` and `seat_locks.expires_at > NOW()`.
3. `seat_locks.user_id == bookings.user_id`.
4. Every `show_seats` row has `status == 'HELD'`, `active_lock_id == seat_locks.id`, `booking_id == bookings.id`, and `hold_expires_at > NOW()`.
5. Every `booking_seats` row has `status == 'HELD'` and matches the exact seat set on `seat_locks`.

### 4.5 Transaction Boundaries & Atomicity Matrix

No database transaction is ever held open across external HTTP/gateway/SMTP calls.

| Operation | Transaction Scope | Atomic DB Writes | External Side Effects (Outside TX / `afterCommit`) |
| --- | --- | --- | --- |
| Acquire seat lock | Short TX after Redis Phase 1 | `seat_locks` (`ACTIVE`), `show_seats` (`HELD`) | Redis Phase 2 `confirm_seats.lua`; WS `SEAT_HELD` (`afterCommit`) |
| Release seat lock | Short TX | `seat_locks` (`RELEASED`), `show_seats` (`AVAILABLE`) | Redis `release_seats.lua`; WS `SEAT_RELEASED` (`afterCommit`) |
| Create booking | Single TX | `idempotency_keys`, `bookings` (`PENDING_PAYMENT`), `booking_seats` (`HELD`), link `show_seats.booking_id` | None (pre-check Redis before TX) |
| Initiate payment (`TX1`) | Short TX | `idempotency_keys`, `payments` (`INITIATED`) | Gateway call executes **after** `TX1` commits |
| Finalize payment (`TX2`) | Single TX (`READ COMMITTED` + `FOR UPDATE`) | `payments` (`SUCCEEDED` or `REFUND_PENDING`), `bookings`, `seat_locks`, `show_seats`, `booking_seats`, `tickets`, `outbox_events` | Redis cleanup; WS `SEAT_BOOKED`/`SEAT_RELEASED` (`afterCommit`); outbox emails |
| Refund execution | `TX_A` claim → Gateway → `TX_B` finalize | `payments` (`REFUNDED` / `REFUND_FAILED` + retry), `outbox_events` | Simulated refund call **outside** DB TX |
| Expiry reaper | Per-batch TX (`SKIP LOCKED`) | `seat_locks`, `bookings`, `booking_seats`, `show_seats`, `outbox_events` | Redis `release_seats.lua`; WS `SEAT_RELEASED` (`afterCommit`) |
| QR ticket validation | Single atomic SQL `UPDATE` | `tickets` (`VALID → USED`) | None (row count `1` vs `0` prevents races) |
| Show cancellation | Single TX (or chunked bookings) | `shows` (`CANCELLED`), all bookings/seats/tickets, `payments` (`REFUND_PENDING`), `outbox_events` | WS & refund worker after commit |

> Spring rules: `Isolation.READ_COMMITTED` + explicit `FOR UPDATE` in canonical order; no self-invocation of `@Transactional` methods; WebSocket events published solely via `TransactionSynchronizationManager.registerSynchronization(... afterCommit())`.

### 4.6 Payment Timeout, Late Callback & Refund Recovery
- **Timeout:** Gateway call timeout (`10s` client timeout) transitions `INITIATED → TIMED_OUT` (and a reaper catches stuck `INITIATED` rows past `timeout_at`). If the user retries with the same `Idempotency-Key`, return the existing payment state; a new attempt requires a new `Idempotency-Key` only if lock TTL remains.
- **Duplicate callback:** Same `idempotency_key` or `gateway_txn_id` on an already-`CONFIRMED` booking returns `200 OK` no-op (zero extra bookings/tickets).
- **Late / second charge:** A distinct `gateway_txn_id` succeeding for a booking that is `CONFIRMED`, `EXPIRED`, or `CANCELLED` is persisted as `SUCCEEDED → REFUND_PENDING` (`refund_reason = 'DUPLICATE_OR_LATE_PAYMENT'`).
- **Refund retry worker:** `@Scheduled(fixedDelay = 15_000)` claims rows with `FOR UPDATE SKIP LOCKED`, calls simulated refund using deterministic `refund:{paymentId}` key, retries `REFUND_FAILED` with exponential backoff (`30s → 2m → 10m → 30m → 2h`), and flags `requires_manual_review = TRUE` after `5` attempts with admin alert.

---

## 5. Failure-Handling Strategy

### 5.1 Strict Fail-Closed Redis Policy (v1)

- **Design:** All locking calls go through `SeatLockPort`. In v1, **`RedisSeatLockStrategy`** is the sole implementation (behind a Resilience4j circuit breaker + timeout). No `DB_FALLBACK` strategy is implemented in v1.
- **Behavior when Redis is unavailable:**
  - `POST /shows/{id}/locks` → `503 SEAT_LOCK_SERVICE_UNAVAILABLE` (zero PG lock rows written).
  - `DELETE /shows/{id}/locks/{token}` → `503 SEAT_LOCK_SERVICE_UNAVAILABLE` (lock expires naturally at PG/Redis TTL).
  - `POST /bookings` → `503 SEAT_LOCK_SERVICE_UNAVAILABLE` (never creates a booking without validating live Redis + PG lock).
  - `POST /bookings/{ref}/payments` → `503 SEAT_LOCK_SERVICE_UNAVAILABLE` *before* calling the gateway (zero customer charge attempted).
  - Payment webhook (`TX2`) if Redis dies *mid-flight* after gateway already succeeded → records `Payment = SUCCEEDED → REFUND_PENDING` (`REDIS_UNAVAILABLE_DURING_CONFIRMATION`); never confirms blindly without Redis + PG validation.
  - Every Redis failure logs `ERROR` with `traceId`, `operation`, `showId`, `exceptionType`, and `circuitState`.
- **Future extensibility:** Adding a PostgreSQL fallback later only requires implementing `DbFallbackSeatLockStrategy implements SeatLockPort` and loosening `chk_seat_locks_lock_source` in a new Flyway migration.

### 5.2 Complete Crash & Consistency Recovery Matrix (Redis ↔ PostgreSQL)

All Redis keys use a **two-phase TTL**:
- Phase 1 (`acquire_seats.lua`): `seatlock:{showId}:{seatId}` = `{userId}:{tokenHash}:PROVISIONAL`, **`EX 30`**.
- Phase 2 (`confirm_seats.lua`, after PG commit): rewritten to `{userId}:{tokenHash}:ACTIVE`, **`EX remainingSeconds`** (max `300s`).
- Ownership-checked delete (`release_seats.lua`): compares `{userId}:{tokenHash}` prefix before `DEL` so delayed cleanup can **never** delete another user's newer lock.

| Failure Scenario | Redis State | PostgreSQL State | Automated Recovery | Worst-Case Window |
| --- | --- | --- | --- | --- |
| **1. Redis acquire OK, PG TX fails** | `PROVISIONAL` (`EX 30`) | Unchanged (rolled back) | `catch` runs `release_seats.lua` | `<= 30s` auto-expiry if compensation fails |
| **2. App crashes between Redis acquire & PG commit** | `PROVISIONAL` (`EX 30`) | No `seat_locks` row; `AVAILABLE` | Reconciler deletes `PROVISIONAL` keys `> 10s` old lacking `ACTIVE` PG row | `<= 30s` even if reconciler down |
| **3. App crashes after PG commit, before Phase 2 confirm** | `PROVISIONAL` (`EX 30`) or missing | `seat_locks = ACTIVE`, `show_seats = HELD` (`+300s`) | Reconciler restores/upgrades key with remaining TTL. Rival acquiring Redis after `30s` is **rejected by PG `FOR UPDATE` (`409`)** and compensated immediately | Zero double-booking; resynced within `10s` |
| **4. PG confirm/release commits, Redis cleanup fails** | Stale `ACTIVE` key (old `tokenHash`) | `BOOKED` or `AVAILABLE`; `seat_locks != ACTIVE` | Reconciler verifies `tokenHash` against `seat_locks` and runs `release_seats.lua` | `<= 10s` reconciler (`<= 300s` TTL cap) |
| **5. Redis restarts / flushes all keys** | Empty | Intact (`ACTIVE` holds remain in PG) | On outage: **strict fail-closed `503`**. After Redis returns, reconciler rebuilds `ACTIVE` keys from PG (`NX EX remainingTTL`) before normal traffic succeeds | Zero double-booking; healed within `10s` of Redis recovery |
| **6. Lock expires while payment is processing** | Expired / held by someone else | `seat_locks = EXPIRED` or owned by rival | `TX2` fails the 5 checks → `Payment = REFUND_PENDING`, `Booking = EXPIRED`, auto-refund runs | Zero double-booking; zero lost funds |
| **7. Duplicate QR scan at two gates** | N/A | Atomic `UPDATE tickets SET status='USED' WHERE status='VALID'` | Exactly one returns `rows=1`; rival returns `409 TICKET_ALREADY_USED` | Instantaneous |

### 5.3 Background Schedulers (`@Scheduled`, multi-instance safe via `FOR UPDATE SKIP LOCKED`)
1. **Expiry Reaper (`10s`):** Expires `seat_locks` & `bookings`, frees `show_seats`, marks `booking_seats = RELEASED`, writes `outbox_events`, cleans Redis & broadcasts `SEAT_RELEASED` post-commit.
2. **Redis ↔ PG Reconciler (`10s`):** Restores missing/provisional active locks from PG; deletes orphaned `PROVISIONAL` (`> 10s`) and stale `ACTIVE` Redis keys.
3. **Payment Timeout & Refund Worker (`15s`):** Marks timed-out `INITIATED` payments `TIMED_OUT`; retries `REFUND_PENDING` / retriable `REFUND_FAILED`.
4. **Outbox Dispatcher (`5s`):** Claims pending events with `SKIP LOCKED`, sends emails (Mailpit) & in-app notifications, resets stuck `PROCESSING` rows (`> 2m`).
5. **Consistency Drift Audit (`5m`):** Runs §2.3 audit query; alerts if any row returned.

---

## 6. Testing Plan & Updated Implementation Roadmap

### 6.1 Testing Strategy (JUnit 5 + Mockito + Testcontainers: PostgreSQL 16 + Redis 7)

**Unit tests:**
- Booking & payment `EnumMap` state transitions (legal + illegal).
- Pricing & tax calculator (`BigDecimal` rounding).
- HMAC-SHA256 QR payload signing, tampering, expiry checks.
- JWT access/refresh rotation & family-reuse revocation.
- `SeatLockPort` error mapping (`RedisConnectionFailureException` → `503`).

**Mandatory integration & concurrency suite (Testcontainers):**
1. **50-concurrent-user same-seat race (end-to-end):** 50 distinct users start on a `CountDownLatch` barrier and attempt lock → book → pay on the exact same `(showId, seatId)`. Assert:
   - Exactly **1** succeeds (`200`/`201`) and **49** receive `409 Conflict`.
   - `show_seats`: status `BOOKED`, `booking_id` set, `active_lock_id` null.
   - `booking_seats`: **exact count = 1** row in `('HELD', 'CONFIRMED')` (specifically `CONFIRMED`).
   - `bookings`: **exact count = 1** `CONFIRMED` booking.
   - `seat_locks`: **exact count = 1** `CONSUMED`; **0** `ACTIVE`.
   - `payments`: **exact count = 1** `SUCCEEDED`; `tickets`: **exact count = 1** `VALID`.
   - Drift-audit query (§2.3) returns **0 rows**.
2. **Multi-seat all-or-nothing & deadlock test:** Concurrent `{A1, A2}` and `{A2, A1}` requests → zero deadlocks, zero partial locks, winner holds both.
3. **Lock expiry test:** Fast-forward `Clock` / `expires_at` → booking creation rejected (`409 LOCK_EXPIRED`), reaper releases seats, `show_seats = AVAILABLE`, `booking_seats = RELEASED`, drift audit = 0.
4. **Expired-lock payment & refund recovery:** Lock expires mid-payment → `409 LOCK_EXPIRED`, `payments = SUCCEEDED → REFUND_PENDING → REFUNDED`, **0** tickets issued; forced refund failure retries with backoff and flags `requires_manual_review` after 5 attempts.
5. **Duplicate payment callback test:** Concurrent replay of same `Idempotency-Key` / `gateway_txn_id` → 1 booking confirmed, 1 payment row, 1 ticket set; distinct late `gateway_txn_id` → auto-refunded (`DUPLICATE_OR_LATE_PAYMENT`).
6. **Wrong-owner release test:** User B tries to delete User A's `lockToken` → `403`, User A's Redis key + `seat_locks` row untouched.
7. **Two-phase Redis crash recovery test:** Fail after `PROVISIONAL` acquire before PG commit (verify cleanup/reconciler); fail after PG commit before Phase 2 confirm (verify rival gets `409` from PG and reconciler restores key).
8. **Redis-unavailable strict fail-closed test:** Stop Redis container → assert `POST /locks`, `POST /bookings`, and `POST /payments` all return **`503 SEAT_LOCK_SERVICE_UNAVAILABLE`**, **0** new PG locks/bookings/charges written, error logged, and normal operation resumes after Redis restarts + reconciles.
9. **Concurrent ticket scan test:** 10 threads scan same `ticket_code` → exactly 1 `VALID`, 9 `409 TICKET_ALREADY_USED`.
10. **Show overlap test:** Concurrent overlapping shows on same screen → `excl_shows_no_overlap` allows exactly 1.

### 6.2 Updated Phased Implementation Roadmap

| Phase | Scope | Exit Criteria |
| --- | --- | --- |
| **Phase 1 — Foundation** | `docker-compose.yml`, Spring Boot 3.x + Maven, Flyway `V1__init_schema.sql` (all 19 tables), `shared` kernel (`ProblemDetail`, `Clock`, `TraceId`, OpenAPI), React/Vite + Tailwind scaffold | Services boot healthy; Flyway validates cleanly; `/actuator/health` & Swagger UI live |
| **Phase 2 — Auth & RBAC** | Register/login, JWT + refresh rotation/reuse detection, logout, forgot/reset password (Mailpit), profile, `theatre_assignments` guards, React auth flow + single-flight refresh | Auth unit & integration tests pass; role/ownership matrix enforced |
| **Phase 3 — Core Catalog** | Movies CRUD/search/filter, theatres/screens/layout editor, maintenance seat blocks, show scheduling (`EXCLUDE USING gist`), seed data script | Overlap test passes; catalog & owner UIs functional |
| **Phase 4 — Seat Locking & Real-Time** | `SeatLockPort`, `RedisSeatLockStrategy`, Lua scripts (`acquire`, `confirm`, `release`), two-phase lease, reconciler, expiry reaper, STOMP post-commit broadcasts, interactive seat map UI | **50-user race, multi-seat, wrong-owner, crash-recovery & Redis-503 Testcontainers tests all green** |
| **Phase 5 — Booking, Payment & Tickets** | `BookingSeatSyncService`, booking/payment state machines, idempotent payment simulator, `TX1`/`TX2` + refund retry worker, ZXing QR + OpenPDF tickets, atomic staff scanner UI | Expired-lock refund, duplicate webhook, timeout & concurrent scan tests green |
| **Phase 6 — Engagement, Analytics & Polish** | Outbox email + in-app notifications, verified-booking reviews, admin/owner analytics, active-locks & failed-payment monitors, drift-audit endpoint, README with diagrams & benchmark results | Full end-to-end demo & full test suite pass |

---

## 7. Technical Decisions & Trade-Offs (ADRs)

| # | Decision | Rationale | Accepted Trade-Off |
| --- | --- | --- | --- |
| ADR-1 | Modular monolith (no Kafka/microservices) | Keeps transactional consistency simple, deployment lightweight, and placement demo clear | Single deployable scaling unit (more than enough for CineBook's scope) |
| ADR-2 | Strict fail-closed Redis (`503`) in v1 | Guarantees single, simple, auditable locking path with zero silent bypass risk | New bookings pause temporarily during a Redis outage until Redis recovers |
| ADR-3 | `SeatLockPort` interface | Isolates Redis mechanics from `booking`/`payment` so `DB_FALLBACK` can be added later | Minimal interface indirection |
| ADR-4 | Two-phase Redis lease (`30s → 300s`) | Bounds crash-between-Redis-and-PG unavailability to `<= 30s` automatically | One extra small Lua RTT on lock acquisition |
| ADR-5 | Materialized `show_seats` + `booking_seats` partial unique index | Fast O(screen seats) reads + `FOR UPDATE` row target + storage-engine uniqueness guarantee | Requires disciplined sync via `BookingSeatSyncService` + drift-audit query |
| ADR-6 | PostgreSQL `EXCLUDE USING gist` for shows | Race-condition-proof overlap prevention with 15-min turnaround buffer | Requires `btree_gist` extension |
| ADR-7 | `TX1` → Gateway → `TX2` payment split | Never holds DB connections/locks across slow external I/O | Requires handling expired locks at `TX2` via `REFUND_PENDING` |
| ADR-8 | Transactional `outbox_events` + `afterCommit()` WS | Guarantees emails/notifications/WS never fire for rolled-back transactions | Slight async delivery latency (`< 5s` for outbox) |
| ADR-9 | `READ COMMITTED` + canonical `FOR UPDATE` | Avoids `SERIALIZABLE` retry storms while eliminating deadlocks & double-booking | Developers must follow canonical table/row lock ordering |
| ADR-10 | HMAC-SHA256 QR + atomic `UPDATE ... WHERE status='VALID'` | Prevents forged tickets and simultaneous duplicate gate entries | Secret key must be managed cleanly via env var |

---

## 8. Unresolved Questions & Default Assumptions

None of these block Phase 1, and defaults are noted in parentheses — confirm or override before we begin coding:

1. **Booking cancellation cutoff & refund policy:** Should customers be allowed to cancel a `CONFIRMED` booking up to **2 hours before showtime** with a **100% simulated refund** (default), or apply a partial fee / disallow cancellation?
2. **Pricing fees & tax:** Default `convenience_fee = 25.00 INR/seat`, `tax_amount = 18% GST on convenience_fee` (or flat percentage)?
3. **Max seats per lock/booking:** Currently capped at **10** in `chk_seat_locks_count` — keep 10?
4. **Refresh token transport:** `HttpOnly; SameSite=Strict` cookie for React (default) with optional body/header mode disabled for browser — confirm if Swagger UI testing needs a convenience setting in `dev` profile only.
5. **Show turnaround buffer:** Currently **15 minutes** between consecutive shows in `excl_shows_no_overlap` — keep 15 minutes?
6. **Seeded demo accounts:** Include dev-only seeded accounts (`ADMIN`, `THEATRE_OWNER`, `STAFF`, `CUSTOMER`) with sample movies/theatres/shows in a Flyway `dev` repeatable script? (Recommended for instant local demo.)

---

> **Next step:** Review this finalized specification and reply with approval to begin **Phase 1** (plus any overrides to Section 8).
