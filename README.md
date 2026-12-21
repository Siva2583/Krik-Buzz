# Krikbuzz Live — Day 1

Day 1 backend foundation for Krikbuzz Live (Spring Boot 3, Java 17+, Maven, PostgreSQL, Flyway). This folder is a standalone generated deliverable; copy its contents into your own project only after review.

## Day 1 scope

- Public health endpoint.
- PostgreSQL schema for users and ball deliveries, managed by Flyway.
- Signup/login with BCrypt and JWT; public signup always creates a FAN.
- Admin bootstrap from environment variables.
- Public demo match and cursor-based ball history.
- Single-instance scheduled simulator, one legal delivery every three seconds, with restart-safe database sequence.
- Admin-only manual simulation endpoint.

The Day 1 simulator intentionally uses legal deliveries only; extras, innings/cycle progression, scoreboard and WebSockets are not part of this implementation phase.

## Requirements

- Java 17 or newer
- Maven 3.9+
- PostgreSQL 14+

Create a database named `krikbuzz`. Set the following environment variables before starting:

| Variable | Required | Description |
|---|---:|---|
| `DATABASE_URL` | Yes for production | JDBC URL, e.g. `jdbc:postgresql://localhost:5432/krikbuzz` |
| `DATABASE_USERNAME` | Yes for production | Database login (default local dev: `postgres`) |
| `DATABASE_PASSWORD` | Yes for production | Database password (default local dev: `postgres`) |
| `JWT_SECRET` | Yes | Random secret of at least 32 UTF-8 bytes; never commit it |
| `ADMIN_EMAIL` | Recommended | Seeds an admin if both admin variables are supplied |
| `ADMIN_PASSWORD` | Recommended | Admin password; use a strong unique secret |
| `ADMIN_NAME` | No | Display name (default `Krikbuzz Admin`) |
| `JWT_EXPIRATION_MINUTES` | No | Token lifetime, default 720 |
| `SIMULATOR_ENABLED` | No | Enables 3-second auto feed, default true |
| `PORT` | No | HTTP port, default 8080 |

Local example (Linux/macOS shell; replace secrets):

```bash
export DATABASE_URL='jdbc:postgresql://localhost:5432/krikbuzz'
export DATABASE_USERNAME='postgres'
export DATABASE_PASSWORD='your-local-db-password'
export JWT_SECRET='replace-with-a-random-secret-at-least-32-bytes-long'
export ADMIN_EMAIL='admin@example.com'
export ADMIN_PASSWORD='replace-with-a-strong-admin-password'
cd backend
mvn spring-boot:run
```

Windows PowerShell: use `$env:JWT_SECRET = '...'` syntax for each variable. In IntelliJ, create a Spring Boot run configuration for `com.krikbuzz.live.KrikbuzzLiveApplication` and place the environment variables in **Run/Debug Configurations → Environment variables**.

## Endpoints

- `GET /api/health` — public; returns `{"status":"ok"}`.
- `POST /api/auth/signup` — public; JSON `{"email":"fan@example.com","password":"password123","name":"Fan"}`.
- `POST /api/auth/login` — public; JSON `{"email":"fan@example.com","password":"password123"}`.
- `GET /api/matches` — public; includes the `demo` match.
- `GET /api/matches/demo/balls?since=0` — public; ascending sequence history strictly greater than the cursor.
- `POST /api/matches/demo/simulate` — admin bearer token; JSON `{"count":2}` (1–20).

Signup/login return `{"token":"...","user":{"id":1,"email":"...","name":"...","role":"FAN"}}`. Use `Authorization: Bearer <token>` for admin simulation. A fan gets 403; a missing token gets 401.

```bash
curl -i http://localhost:8080/api/health
curl -i -X POST http://localhost:8080/api/auth/signup -H 'Content-Type: application/json' -d '{"email":"fan@example.com","password":"password123","name":"Fan"}'
curl -i http://localhost:8080/api/matches/demo/balls?since=0
```

## Design notes and known boundaries

- PostgreSQL is the durable source of truth. The scheduler calculates the next sequence from the latest persisted row, so process restart does not reset sequence.
- A per-match JVM lock serializes scheduled and manual writes on a single instance, as the roadmap directs. It is not a distributed lock: run one instance in this phase.
- Demo match metadata is currently a stable in-code response; the required Day 1 schema only includes `users` and `balls`.
- The simulator keeps the event model deliberately simple for Day 1. It does not yet implement extras, wicket progression, scoreboard, or realtime delivery.
- The default JWT secret is empty by design; startup fails until `JWT_SECRET` is supplied. Never use a committed secret.
- Admin seeding is idempotent. Supplying only one of `ADMIN_EMAIL` or `ADMIN_PASSWORD` makes startup fail rather than silently skipping a partial setup.
- No deployment-provider-specific configuration was added because the roadmap attachment did not identify a provider. Configure the production database URL and environment variables in your chosen host.

## Tests

```bash
cd backend
mvn test
```

The Spring context test needs a reachable PostgreSQL instance because Flyway and JPA use the configured database. Execution has not been performed in this workspace (Maven is not installed here); run the commands locally and share any error output for debugging.
