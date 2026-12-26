# Krikbuzz Live

A real-time, single-match cricket centre built with Spring Boot, PostgreSQL, React/Vite, native WebSockets, Redis, and optional Kafka. The always-live demo match uses id `demo` and generates a delivery every three seconds by default.

This source now includes local Redis/Kafka integration, PWA/offline support, voice Ask, wicket Web Push, and innings highlights. It has not been deployed to your Render services or tested against your database, Redis, Kafka, Groq, or real push providers. Do not claim external latency/load goals are passed until the acceptance checks below are run.

## Architecture

```text
React/Vite PWA
  ├─ REST /api/* for auth, match data, predictions, chat, Ask, push subscriptions
  ├─ WebSocket /ws with per-match sequence cursor and catch-up
  ├─ local snapshot + service worker for offline scorecard shell
  └─ browser speech recognition/synthesis where available

Spring Boot instances
  ├─ PostgreSQL: authoritative users, sequenced balls, predictions, chat, summaries, push subscriptions
  ├─ Redis Pub/Sub: cross-instance WebSocket fanout
  ├─ Redis scripts/leases: shared chat rate limit, match lock, single simulator leader
  ├─ Kafka topic krikbuzz.public-chat: accepted chat event stream for consumers
  ├─ Groq: asynchronous commentary, moderation, grounded Ask, innings highlights
  └─ Web Push: VAPID-signed wicket notifications
```

PostgreSQL is the durable source of truth. On reconnect, a client supplies its last `seq`; the WebSocket handler replays stored balls in order, buffers concurrent live deliveries, then moves to live fanout. Redis Pub/Sub reduces cross-instance fanout latency but is not durable; reconnect replay still comes from PostgreSQL. The browser detects sequence gaps and uses the REST cursor to recover missed balls.

Kafka is used for the public-chat event stream, not as the ball replay store. Each accepted chat message commits to PostgreSQL, fans out through Redis, and is published asynchronously to Kafka. A Kafka outage does not roll back the persisted chat. Redis is also used for a shared 5 messages / 10 seconds rate limit and cross-instance simulator/match locks.

## Features

- JWT signup/login, FAN default role, server-side ADMIN authorization.
- Continuously simulated demo match, durable monotonically increasing ball sequence, legal-ball score calculations, current-cycle score reset.
- Ordered replay/live WebSocket delivery and REST recovery cursor.
- Predictions locked after over start, unique user/over constraint, scoring, and leaderboard events.
- Persistent public match chat, Redis-shared rate limiting, Groq moderation with fail-closed behavior when configured moderation is unavailable, and HTTP 422 for blocked messages.
- Asynchronous one-line ball commentary, grounded Ask with local scope checks and numeric fact validation, and three innings highlights with fact-based fallback.
- Redis multi-instance fanout and single-simulator lease; Kafka public-chat event topic.
- Push notification subscription storage and VAPID wicket notifications.
- Mobile Live/Predict/Fans/Ask tabs, sticky scoreboard, ball chips and distinct event animation, reconnect/error/empty/offline states, keyboard focus and reduced-motion styles.
- Installable PWA shell, recent offline score snapshot, browser voice Ask and answer read-aloud when supported.

## Local development

Requirements: Java 17+ (Java 21 recommended), Maven 3.9+, Node 20/npm 10, Docker Compose.

Start local data services from `backend/`:

```sh
docker compose -f docker-compose-realtime.yml up -d
```

The included Compose setup starts PostgreSQL, Redis, and single-node KRaft Kafka for development only. Set environment variables before starting the service:

```sh
export DATABASE_URL=jdbc:postgresql://localhost:5432/krikbuzz
export DATABASE_USERNAME=postgres
export DATABASE_PASSWORD=postgres
export JWT_SECRET='generate-a-random-secret-at-least-32-bytes-long'
export ADMIN_EMAIL=admin@example.test
export ADMIN_PASSWORD='set-a-strong-password'
export REDIS_ENABLED=true
export REDIS_HOST=localhost
export REDIS_PORT=6379
export KAFKA_CHAT_ENABLED=true
export KAFKA_BOOTSTRAP_SERVERS=localhost:9092
```

Then from `backend/`:

```sh
mvn -Pfull-stack package
java -jar target/krikbuzz-live-0.1.0.jar
```

`full-stack` rebuilds the sibling `frontend/` and puts Vite output in Spring Boot static resources. The standalone backend package also includes the last built static UI. Flyway applies database migrations on startup. Set `SIMULATOR_ENABLED=false` to stop automatic deliveries. `GROQ_API_KEY` enables AI paths; without it, ball commentary and innings summary use deterministic factual fallbacks and Ask safely refuses.

For frontend development:

```sh
cd frontend
npm ci
npm run dev
```

Vite serves the UI and proxies `/api` and `/ws` to the backend on port 8080.

## Render deployment variables

Set these on the backend web service using the provider's internal connection values:

| Variable | Purpose |
|---|---|
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Existing PostgreSQL service |
| `JWT_SECRET` | Random secret at least 32 bytes |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME` | Admin bootstrap identity |
| `REDIS_ENABLED=true` | Enables Redis fanout, shared rate limiting and distributed locks |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USERNAME`, `REDIS_PASSWORD` | Managed Redis connection |
| `REDIS_SSL_ENABLED` | Set true only if the Redis endpoint requires TLS |
| `KAFKA_CHAT_ENABLED=true` | Enables Kafka public-chat stream |
| `KAFKA_BOOTSTRAP_SERVERS` | Kafka broker host(s), comma-separated |
| `KAFKA_SECURITY_PROTOCOL`, `KAFKA_SASL_MECHANISM`, `KAFKA_SASL_JAAS_CONFIG` | Managed Kafka TLS/SASL if required |
| `GROQ_API_KEY` | AI commentary, moderation, Ask and innings summary |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | Background browser push; keep private key secret |
| `PORT` | Render-provided port, consumed automatically |

Generate VAPID keys with `npx web-push generate-vapid-keys`. Pre-create Kafka topic `krikbuzz.public-chat` if the hosted Kafka account does not permit topic creation. Do not commit secrets. The Docker Compose file is not a production HA deployment.

Migrations V3 and V4 add push subscriptions and innings summaries. Flyway will apply them at startup; do not edit existing migrations on a deployed database.

## API contract

| Method | Path | Access | Purpose |
|---|---|---|---|
| GET | `/api/health` | public | `{ "status": "ok" }` |
| POST | `/api/auth/signup` | public | Create FAN and return token/user |
| POST | `/api/auth/login` | public | Return token/user |
| GET | `/api/matches` | public | Demo match listing |
| GET | `/api/matches/demo` | public | Match metadata and current-cycle score |
| GET | `/api/matches/demo/balls?since=N` | public | Ordered persisted balls after cursor |
| POST | `/api/matches/demo/predictions` | authenticated | Submit bucket for an unstarted over |
| GET | `/api/matches/demo/leaderboard` | public | Prediction leaderboard |
| POST/GET | `/api/matches/demo/chat` | write authenticated / read public | Persisted moderated public chat |
| POST | `/api/matches/demo/ask` | public | Grounded answer or refusal |
| GET | `/api/matches/demo/summaries` | public | Recent three-highlight innings summaries |
| GET | `/api/push/public-key` | public | VAPID application server key |
| POST/DELETE | `/api/push/subscriptions` | authenticated | Register/remove current browser endpoint |
| POST | `/api/matches/demo/simulate` | ADMIN | Manually generate 1–20 deliveries |
| WS | `/ws?matchId=demo&since=N` | public | Ordered replay, then live JSON frames |

Protected requests use `Authorization: Bearer <token>`. Expected statuses include 401 without auth, 403 for FAN simulation, 409 for duplicate/started predictions, 422 for blocked chat, and 429 for chat limit exceeded.

## Tests and verification

Frontend:

```sh
cd frontend
npm ci
npm test
npm run build
```

Backend:

```sh
cd backend
mvn test
mvn package
```

When building from the full project to rebuild the UI into the JAR, use `mvn -Pfull-stack package`.

The frontend Node test suite covers upcoming-over target behavior and ball replay merge/order. Backend unit tests cover health, Ask scope/grounding, chat rate limiter, prediction bucket scoring, legal-ball score behavior and cycle reset, innings summary fallback, Redis realtime publish/fallback, and Kafka public-chat publication. These unit tests and the production frontend build passed in the workspace. No PostgreSQL/Redis/Kafka/Groq/Web Push provider deployment was exercised here.

Before declaring hosted acceptance, verify:

1. Flyway V3/V4 applied on the existing Render database.
2. Auth, API contract, role checks, predictions, chat 422/429, Ask grounding, and summary endpoint against the deployed service.
3. Two backend instances both receive balls, commentary, leaderboard, chat and summary events through Redis.
4. Shared chat rate limit and simulator lock work across those instances.
5. Kafka `krikbuzz.public-chat` receives post-commit JSON events keyed by match id.
6. Browser reconnect replay after a disconnect and sequence-gap recovery while connected.
7. VAPID subscription and real device wicket notification.
8. Install/offline score snapshot and voice Ask on supported mobile browsers.
9. 50-client delivery latency, Render resource behavior, and a realistic load test before making claims about 100,000 fans or sub-second delivery.

## Scaling boundary

Redis enables cross-instance realtime fanout, globally shared rate limiting, distributed match locks, and single-simulator scheduling. It does not make the current deployment proven at 100,000 concurrent sockets. At that scale, measure per-instance connection capacity and database catch-up load; likely next steps are more WebSocket replicas, a dedicated durable event/replay strategy, reconnect backoff/jitter, database query/index profiling, and monitored bounded worker pools. Kafka currently streams public chat, not every ball. The one-second/50-client target remains unverified until measured on the target hosting plan.
