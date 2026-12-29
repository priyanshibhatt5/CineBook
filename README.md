# CineBook

Real-time movie ticket booking platform built as a **modular monolith** with **Java 21 / Spring Boot 3.4.3**, **React + Vite (JavaScript) + Tailwind CSS**, **PostgreSQL 16**, **Redis 7**, and **Spring Security**.

> **Status:** Phase 2 — Authentication & RBAC implemented. Movie, theatre, screen, show, seat-locking, booking, payment, ticket, review, and analytics modules are reserved for Phases 3–6.

## Repository Structure

```text
CineBook/
├── docker-compose.yml       # PostgreSQL 16, Redis 7 (noeviction), Mailpit
├── .env.example             # Local infrastructure env template
├── backend/                 # Spring Boot 3.4.3 modular monolith (Java 21, Maven Wrapper)
└── frontend/                # React + Vite + JavaScript + Tailwind CSS
```

## Authentication Architecture (Phase 2)

- **Registration & Login:** BCrypt cost-12 password hashing, strict password policy (8–72 chars with uppercase, lowercase, digit, special character), duplicate email rejection (`409 EMAIL_ALREADY_EXISTS`), timing-equalized invalid-login response (`401 INVALID_CREDENTIALS`). Public registration always assigns **`CUSTOMER`** only.
- **JWT Access Token (in memory):** Short-lived HS256 JWT (`PT15M`) signed via Nimbus (`spring-boot-starter-oauth2-resource-server`). Validates signature, issuer, expiry, and claims (`sub`, `email`, `roles`, `jti`). Stored strictly in frontend JS memory (`tokenStore.js`) — never `localStorage` or `sessionStorage`.
- **Refresh Token (HttpOnly cookie):** Cryptographically random 256-bit opaque token stored **SHA-256 hashed** in PostgreSQL `refresh_tokens`. Delivered via `cinebook_refresh` cookie (`HttpOnly; SameSite=Strict; Path=/api/v1/auth; Secure` in production).
- **Rotation & Reuse Detection:** Every `/auth/refresh` acquires a PostgreSQL `PESSIMISTIC_WRITE` row lock, rotates the token, revokes the old one (`ROTATED`), and links `replaced_by_id`. Replaying any already-revoked token triggers **`REUSE_DETECTED`** and revokes the entire `family_id` (`noRollbackFor = ApiException.class` guarantees the revocation commits!).
- **CSRF Double-Submit Protection:** `CookieCsrfTokenRepository.withHttpOnlyFalse()` sets readable `XSRF-TOKEN` (`SameSite=Strict`, `Secure` in prod). Cookie-authenticated state-changing endpoints (`/auth/refresh`, `/auth/logout`) strictly require matching `X-XSRF-TOKEN` header (`403` if missing/mismatched). Bearer-header API calls follow Spring Security's standard RFC 6750 exemption (browsers do not attach `Authorization` headers cross-site).
- **Password Reset:** `POST /auth/forgot-password` always returns uniform `202 Accepted` (no email enumeration), persists SHA-256 hashed single-use expiring token (`PT15M`), and dispatches the link via Mailpit (`APP_FRONTEND_URL/reset-password?token=...`). Never logs tokens or passwords. Resetting consumes the token and revokes all active refresh sessions.
- **Rate Limiting:** Redis-backed fixed-window counters (`rl:login:...`, `rl:reset:...`) with local in-memory fallback on Redis outage.

### Canonical Roles & Authorization

| Role | Scope |
| --- | --- |
| `CUSTOMER` | Customer-facing endpoints (assigned by default on registration) |
| `ADMIN` | Platform administration (e.g. `GET /api/v1/admin/users`) |
| `THEATRE_OWNER` | Assigned theatre management (Phase 3 enforces `TheatreAccessPolicy` resource checks) |
| `STAFF` | Authorized theatre operations (Phase 3 enforces `TheatreAccessPolicy` resource checks) |

### Phase 2 API Endpoints (`/api/v1`)

| Method & Path | Auth | CSRF | Description |
| --- | --- | :---: | --- |
| `GET /auth/csrf` | Public | — | Issues/refreshes `XSRF-TOKEN` cookie |
| `POST /auth/register` | Public | Exempt | Creates `CUSTOMER` account, returns access JWT + sets refresh cookie |
| `POST /auth/login` | Public | Exempt | Authenticates (rate-limited), returns access JWT + sets refresh cookie |
| `POST /auth/refresh` | Refresh cookie | Required | Rotates refresh cookie & returns fresh access JWT |
| `POST /auth/logout` | Refresh cookie | Required | Revokes refresh token & clears cookie |
| `POST /auth/forgot-password` | Public | Exempt | Uniform `202`, emails single-use reset link (Mailpit in dev) |
| `POST /auth/reset-password` | Public | Exempt | Validates single-use token, updates password, revokes all sessions |
| `GET /users/me` | Bearer JWT | — | Returns authenticated user's profile |
| `PATCH /users/me` | Bearer JWT | Required | Updates `fullName` / `phone` only (prevents role escalation) |
| `GET /admin/users` | `ADMIN` | — | Lists registered users (RBAC demonstration endpoint) |

### Dev-Only Seeded Accounts (`dev` profile only)

Password configured via `DEV_SEED_PASSWORD` (default local value in `application-dev.yml`):
- `admin@cinebook.local` (`ADMIN`)
- `owner@cinebook.local` (`THEATRE_OWNER`)
- `staff@cinebook.local` (`STAFF`)
- `customer@cinebook.local` (`CUSTOMER`)

### Key Environment Variables

| Variable | Default (`dev`) | Purpose |
| --- | --- | --- |
| `SPRING_PROFILES_ACTIVE` | `dev` | Spring profile (`dev` enables Swagger + dev seed) |
| `JWT_SECRET` | *(dev fallback only)* | Required Base64 32+ byte secret for HS256 in prod |
| `JWT_ISSUER` | `https://cinebook.local` | Expected JWT `iss` claim |
| `JWT_ACCESS_TOKEN_TTL` | `PT15M` | Access token lifetime |
| `REFRESH_TOKEN_TTL` | `P7D` | Refresh token lifetime |
| `COOKIE_SECURE` | `false` (`dev`) / `true` (`prod`) | `Secure` cookie flag |
| `APP_FRONTEND_URL` | `http://localhost:5173` | CORS allowlist & password-reset link base URL |
| `MAIL_HOST` / `MAIL_PORT` | `localhost` / `1025` | SMTP server (Mailpit in dev, UI at `http://localhost:8025`) |

## Quick Start

```powershell
# 1. Start PostgreSQL 16, Redis 7, and Mailpit
cd d:\CineBook
Copy-Item .env.example .env
docker compose up -d
docker compose ps

# 2. Run backend (dev profile, Swagger at http://localhost:8080/swagger-ui.html)
cd d:\CineBook\backend
Copy-Item .env.example .env
.\mvnw.cmd spring-boot:run

# 3. Run frontend (http://localhost:5173)
cd d:\CineBook\frontend
Copy-Item .env.example .env
npm.cmd install
npm.cmd run dev
```

## Verification Commands

```powershell
# Backend unit tests
cd d:\CineBook\backend
.\mvnw.cmd test

# Backend Testcontainers integration tests (PostgreSQL 16 + Redis 7)
cd d:\CineBook\backend
.\mvnw.cmd test -Pintegration-tests

# Frontend production build
cd d:\CineBook\frontend
npm.cmd run build
```
