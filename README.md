# Krikbuzz Live

**A live cricket match centre with AI**

Krikbuzz Live is a mobile-first, full-stack match centre built around one requirement: when a delivery happens, every fan should see the same ball, in sequence, and be able to recover cleanly after a connection drops. The live demo match is identified by `demo` and is driven by a server-side simulator.

> **Live demo:** https://krik-buzz-5rzi.onrender.com  
> **Health check:** https://krik-buzz-5rzi.onrender.com/api/health

The demo simulates India vs Australia. Simulated play is clearly a demo feed; it is not connected to an official match-data provider.

## Problem statement

India watches cricket on its phone. During a match, fans open the same screen at the same time: the score must update quickly, a fan who loses network must catch up without missing a ball, and the product should feel alive through commentary, predictions, chat, and match-aware answers.

Krikbuzz Live brings those needs together in one real-time match centre: a live scorecard, ordered ball-by-ball feed, prediction game, leaderboard, fan chat, and **Ask the match**—with a reconnect path based on a persisted sequence number rather than trusting a socket connection to never fail.

## Product overview

- **Match centre:** current innings score, wickets, legal-ball overs, run rate, recent deliveries, and grouped commentary.
- **Live transport:** REST APIs for durable reads and actions; native WebSockets for live ball and event fan-out.
- **Catch-up:** clients reconnect with their last sequence cursor. The server replays stored deliveries in order, buffers deliveries arriving during replay, then switches the connection to live fan-out.
- **Prediction game:** fans choose `0-5`, `6-10`, or `11+` for an upcoming over. Predictions are rejected after the over starts and can be submitted only once per fan per over.
- **Leaderboard:** prediction points are posted after an over is scored.
- **Fan chat:** persisted chat, per-user rate limiting, moderation, and live distribution.
- **AI:** asynchronous ball commentary, fact-grounded Ask, and innings highlights.
- **Bonus features:** wicket Web Push, installable PWA shell with an offline score snapshot, and browser voice input/read-aloud where supported.

## Architecture

The diagram is an animated, standalone SVG. Moving dashes and event dots trace the main data paths; animation is disabled when the viewer requests reduced motion. Add or edit it at **`architecture.svg`** in the repository root. The image below links to that exact file.

![Animated Krikbuzz Live architecture and event flow](architecture.svg)

[Open or download `architecture.svg`](architecture.svg).

### Event path

1. The scheduled simulator creates a demo delivery about every three seconds and persists it with an increasing `seq`, cycle, innings, over, legal-ball position, run/extras and wicket facts.
2. After the database transaction commits, the realtime layer publishes the ball. With Redis enabled, Redis Pub/Sub fans the event across application instances; otherwise, the local fan-out path serves a single instance.
3. Connected clients receive `{ "type": "ball", "seq": N, "ball": { ... } }`. The browser merges by sequence, detects gaps, and asks the existing replay endpoint for missing records.
4. A reconnecting WebSocket registers before replay begins. Stored balls after `since` are enqueued in order; balls arriving during replay are buffered and drained before the connection becomes live.
5. Commentary is generated asynchronously from ball facts and never sits in the delivery transaction. Ask reads database facts first and only returns an AI answer that passes scope and numeric-grounding checks; otherwise it refuses safely.

### Persistence and distribution boundaries

- **PostgreSQL** is the durable source of truth for users, balls, predictions, chat, innings summaries, and push subscriptions. Flyway owns schema migrations.
- **Redis** is optional for local/single-instance operation and required for shared fan-out, a shared chat limiter, and distributed simulator/match locks when scaling out. Redis Pub/Sub is not the replay store; reconnect replay comes from PostgreSQL.
- **Kafka** is an optional post-commit public-chat event stream (`krikbuzz.public-chat`). It is not the ball replay store.
- **Groq** powers model-backed commentary, moderation, Ask, and summaries when `GROQ_API_KEY` is configured. Without a key, deterministic commentary/summary fallbacks are used and Ask refuses rather than inventing match facts. The built-in abuse-term blocklist remains active without Groq.
- **Web Push** uses VAPID application-server keys and the browser service worker. Push is only available after the backend keys are configured, the fan signs in, and browser permission is granted.

## Technology

| Area | Implementation |
|---|---|
| Frontend | React 18, Vite, plain CSS, browser APIs, no UI kit |
| Backend | Java 21 runtime image, Spring Boot 3.4, Spring Web, Security, WebSocket, JPA and JDBC |
| Database | PostgreSQL, Flyway migrations |
| Realtime | Native Spring WebSocket; PostgreSQL replay; optional Redis Pub/Sub fan-out |
| Coordination | Redis shared rate limit, simulator lease and match locks when enabled; local fallback for a single instance |
| Event stream | Optional Kafka producer for accepted public-chat events |
| AI | Groq-compatible chat completions client for commentary, chat moderation, grounded Ask, and summaries |
| Delivery | Docker multi-stage image; Render web service configuration in `render.yaml` |
| Progressive web app | Service worker, web manifest, cached app shell, recent offline score snapshot, Web Push, optional speech APIs |

## Assignment requirements and implementation map

The following maps the requested build criteria to the current project. **Feature presence is not a claim that the latency or load-test target has passed**; the verification checklist below distinguishes implementation from measured acceptance.

### Required contract

| Contract | Route | Behavior |
|---|---|---|
| Health | `GET /api/health` | Returns `{ "status": "ok" }` |
| Sign up | `POST /api/auth/signup` | Accepts `{ "email", "password", "name" }`; returns `{ "token", "user" }`; creates a FAN account |
| Log in | `POST /api/auth/login` | Accepts `{ "email", "password" }`; returns `{ "token", "user" }` |
| Match list | `GET /api/matches` | Lists the demo match |
| Match detail | `GET /api/matches/:id` | Match metadata and calculated score |
| Ball replay | `GET /api/matches/:id/balls?since=<seq>` | Returns persisted balls after `seq`, ordered by sequence |
| Live socket | `WS /ws?matchId=<id>&since=<seq>` | Replays balls after the cursor and then streams live messages; ball frame has `type`, `seq`, and `ball` |
| Prediction | `POST /api/matches/:id/predictions` | Accepts `{ "innings", "over", "bucket" }`; bearer-token protected |
| Leaderboard | `GET /api/matches/:id/leaderboard` | Returns scored prediction totals |
| Chat | `POST /api/matches/:id/chat` | Accepts `{ "text" }`; bearer-token protected |
| Ask | `POST /api/matches/:id/ask` | Accepts `{ "question" }`; returns `{ "answer" }` or a grounded refusal |
| Admin simulation | `POST /api/matches/:id/simulate` | Admin-only manual simulation endpoint |

For the demo, use `id=demo`. Protected calls use `Authorization: Bearer <token>`. The WebSocket ball frame format is:

```json
{
  "type": "ball",
  "seq": 42,
  "ball": {
    "matchId": "demo",
    "seq": 42,
    "cycle": 1,
    "innings": 1,
    "overNo": 6,
    "legalBallNo": 2,
    "runsBat": 4,
    "extraRuns": 0,
    "isLegal": true,
    "isWicket": false
  }
}
```

The example is a shape illustration; live player names, outcomes, and sequence values come from the simulator and persisted match data.

### Mandatory requirements (M1–M7)

| ID | Requirement | Project behavior |
|---|---|---|
| **M1** | Auth and roles | Signup/login issue JWTs. FAN is the default role. ADMIN-only simulation is enforced server-side; admin bootstrap uses `ADMIN_EMAIL` and `ADMIN_PASSWORD`. |
| **M2** | Live feed and correct score | Every ball is persisted with a monotonically increasing match sequence. Score totals are based on the current cycle and innings; overs count legal balls only; run rate is derived from runs and legal balls. |
| **M3** | Realtime and recovery | Native WebSocket fan-out sends sequenced ball frames. Replay queries persisted balls after `since`; buffered events are drained before live delivery. The browser replays gaps and maintains an offline snapshot. **The requested sub-second latency must be measured in the target environment.** |
| **M4** | Predictions and leaderboard | One prediction per fan/match/cycle/innings/over. The service rejects a prediction if that over has started. Correct bucket scores 10; an adjacent bucket scores 3; the other bucket scores 0. The leaderboard updates after scoring. |
| **M5** | Fan chat | Chat is persisted and emitted after commit, with a limit of 5 messages per user per 10 seconds. Blocked messages return HTTP 422; rate-limited messages return HTTP 429. When Groq moderation is configured, moderation failures fail closed. Without a Groq key, a small built-in term blocklist is used; it is not a substitute for comprehensive AI moderation. |
| **M6** | AI features | Commentary is asynchronous and built from ball facts. Ask loads stored match facts, rejects out-of-scope questions, validates numeric claims, and returns a safe refusal if the answer cannot be grounded. Innings summaries provide three highlights with a fact-based fallback. |
| **M7** | Product quality | Responsive match-centre UI, loading/empty/error/reconnecting states, keyboard focus styling, reduced-motion support, mobile navigation, and PWA/offline behavior. |

### Good-to-have and bonus

- **G1 — Multi-instance WebSocket hub:** optional Redis Pub/Sub distributes realtime events across instances. Redis-backed distributed coordination is also available. Multi-instance latency and failure behavior still need load testing.
- **G2 — Innings summary:** an asynchronous summary is generated after an innings ends, with three highlights and a factual fallback.
- **Bonus — Wicket notifications:** VAPID Web Push subscriptions and wicket sends are implemented; Render needs `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, and `VAPID_SUBJECT`.
- **Bonus — PWA/offline:** installable shell, service worker, and recent offline score snapshot.
- **Bonus — Voice Ask:** browser speech recognition and speech synthesis are used where the browser supports them.

### Evaluation rubric from the brief

| Area | What the evaluator looks for | Points |
|---|---|---:|
| Auth and roles | Secure auth; server-side role checks | 10 |
| Live feed and data model | Sequenced balls; replay; correct scorecard | 12 |
| Realtime | 50 clients receive every ball within 1 second; reconnect replay | 20 |
| Predictions and leaderboard | Locking, scoring, no duplicate predictions | 15 |
| Fan chat | Realtime, rate limit, AI moderation | 10 |
| AI features | Grounded commentary/answers and guardrails | 18 |
| Engineering | Contract tests, unit tests, docs, commits, UX | 15 |
| Bonus | Working live bonus features | +30 |

**Do not treat the rubric as a test report.** The live latency, 50-client acceptance case, integration dependencies, and 100,000-fan scaling question are not passed merely because the features exist.

## Match-cycle retention

`CompletedCycleRetentionService` checks once per minute. It only prunes a cycle older than the active cycle after summaries for **both innings** exist. It deletes that older cycle’s balls, predictions, and summaries. It does not delete users, push subscriptions, or chat. The active cycle—including both innings—remains intact. The job logs only when it actually prunes a cycle, so the absence of a prune log means there may simply be no eligible cycle yet.

## Repository layout

```text
.
├── frontend/
│   ├── src/App.jsx                  # Application state, REST, WebSocket and page composition
│   ├── src/components/Scoreboard.jsx
│   ├── src/lib/live-data.js          # Over targeting, notation and ordered replay merge
│   └── src/styles.css
├── backend/
│   ├── src/main/java/com/krikbuzz/live/
│   │   ├── ai/                      # Groq client and async commentary
│   │   ├── auth/ security/ user/    # Signup, login, JWT and roles
│   │   ├── ball/ score/ sim/        # Ball persistence, score math, simulator
│   │   ├── realtime/                # WebSocket replay, local/Redis fan-out
│   │   ├── prediction/ chat/        # Prediction game, chat, moderation and Kafka
│   │   ├── ask/ summary/ push/      # Grounded Q&A, innings summaries, Web Push
│   │   └── retention/               # Completed-cycle retention policy
│   ├── src/main/resources/db/migration/
│   └── scripts/                     # Contract and multi-client WebSocket checks
├── architecture.svg            # Animated architecture and live event-flow diagram
├── Dockerfile
└── render.yaml
```

## Run locally

### Requirements

- Java 17 or later (Java 21 recommended; the Docker runtime uses Java 21)
- Maven 3.9+
- Node.js 20 and npm 10 (the full-stack Maven profile provisions these for its frontend build)
- Docker Compose for the included local PostgreSQL/Redis/Kafka services

### 1. Start local dependencies

From the repository root:

```sh
docker compose -f backend/docker-compose-realtime.yml up -d
```

### 2. Configure the backend

Use local values for the services from Compose. For example:

```sh
export DATABASE_URL='jdbc:postgresql://localhost:5432/krikbuzz'
export DATABASE_USERNAME='postgres'
export DATABASE_PASSWORD='postgres'
export JWT_SECRET="$(openssl rand -hex 32)"
export ADMIN_EMAIL='admin@example.test'
export ADMIN_PASSWORD='replace-with-a-strong-password'
export ADMIN_NAME='Krikbuzz Admin'
export SIMULATOR_ENABLED='true'
export REDIS_ENABLED='true'
export REDIS_HOST='localhost'
export REDIS_PORT='6379'
export REDIS_USERNAME='default'
export REDIS_PASSWORD=''
export REDIS_SSL_ENABLED='false'
export KAFKA_CHAT_ENABLED='true'
export KAFKA_BOOTSTRAP_SERVERS='localhost:9092'
```

If Redis is intentionally disabled for a single local instance, set `REDIS_ENABLED=false`; that selects local fan-out/rate limiting/coordination. Do not use that local fallback as proof of multi-instance behavior.

### 3. Build and run the full stack

From `backend/`:

```sh
mvn -Pfull-stack package
java -jar target/krikbuzz-live-0.1.0.jar
```

The `full-stack` Maven profile runs `npm ci` and the Vite production build, then packages the UI into Spring Boot static resources. Flyway applies migrations on application startup. The app listens on `${PORT:8080}`.

To build just the frontend during development:

```sh
cd frontend
npm ci
npm run dev
```

Vite binds locally and proxies `/api` and `/ws` to the backend at `http://localhost:8080` / `ws://localhost:8080`.

### 4. Check the service

```sh
curl -i http://localhost:8080/api/health
curl -i http://localhost:8080/api/matches/demo
curl -i 'http://localhost:8080/api/matches/demo/balls?since=0'
```

Expected health response:

```json
{"status":"ok"}
```

## Configuration reference

| Variable | Required when | Purpose |
|---|---|---|
| `DATABASE_URL` | Always in hosted environment | JDBC PostgreSQL URL |
| `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Always in hosted environment | Database credentials |
| `JWT_SECRET` | Production | Signing key for bearer tokens; use a strong secret |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD` | Admin bootstrap | Creates the configured ADMIN if absent; if that email already belongs to a FAN account, startup intentionally fails until the conflict is resolved |
| `ADMIN_NAME` | Optional | Display name for bootstrapped admin |
| `SIMULATOR_ENABLED` | Optional; defaults enabled | Toggles the scheduled demo simulator |
| `REDIS_ENABLED` | Optional; defaults disabled | Enables Redis fan-out, shared limiter and distributed locks |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USERNAME`, `REDIS_PASSWORD` | When Redis enabled | Redis connection settings |
| `REDIS_SSL_ENABLED` | Managed TLS Redis | Enables TLS to Redis |
| `KAFKA_CHAT_ENABLED` | Optional; defaults disabled | Enables the public-chat Kafka publisher |
| `KAFKA_BOOTSTRAP_SERVERS` | When Kafka enabled | Broker host list |
| `KAFKA_SECURITY_PROTOCOL`, `KAFKA_SASL_MECHANISM`, `KAFKA_SASL_JAAS_CONFIG` | Managed secured Kafka | Broker security settings |
| `GROQ_API_KEY` | AI-backed paths | Groq-compatible model access for commentary, moderation, Ask and summaries |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY` | Push notifications | VAPID key pair; never expose the private key in frontend code |
| `VAPID_SUBJECT` | Push notifications | VAPID contact URI, e.g. `mailto:ops@example.com` |
| `PORT` | Hosted service | Supplied by Render; Spring reads it automatically |

Generate a VAPID pair with `npx web-push generate-vapid-keys`. Set both keys and the subject in the backend service environment, restart the service, sign in, enable alerts, and grant browser permission. The public-key endpoint returns 503 until both VAPID keys are configured.

The configured admin email must not already belong to a FAN. Either select a new unused `ADMIN_EMAIL`, or promote the intended account in the database before restarting. Do not clear production data to resolve an admin-role conflict.

## API reference

| Method | Path | Auth | Notes |
|---|---|---|---|
| `GET` | `/api/health` | Public | Health check |
| `POST` | `/api/auth/signup` | Public | `{ email, password, name }` → `{ token, user }` |
| `POST` | `/api/auth/login` | Public | `{ email, password }` → `{ token, user }` |
| `GET` | `/api/matches` | Public | Demo match list |
| `GET` | `/api/matches/demo` | Public | Match details and score |
| `GET` | `/api/matches/demo/balls?since=N` | Public | Persisted ordered replay after `N` |
| `GET` | `/api/matches/demo/leaderboard` | Public | Scored prediction totals |
| `POST` | `/api/matches/demo/predictions` | Bearer | `{ innings, over, bucket }` |
| `GET` | `/api/matches/demo/chat` | Public | Recent chat history |
| `POST` | `/api/matches/demo/chat` | Bearer | `{ text }`; 422 moderation block, 429 rate limit |
| `POST` | `/api/matches/demo/ask` | Public | `{ question }` → `{ answer }` |
| `GET` | `/api/matches/demo/summaries` | Public | Recent innings summaries |
| `GET` | `/api/push/public-key` | Public | VAPID public key; 503 if push is not configured |
| `POST` | `/api/push/subscriptions` | Bearer | Register this browser’s push endpoint |
| `DELETE` | `/api/push/subscriptions` | Bearer | Remove this browser’s subscription |
| `POST` | `/api/matches/demo/simulate` | ADMIN | `{ count }`, 1–20 manual deliveries |
| `WS` | `/ws?matchId=demo&since=N` | Public | Replay then live ball/event messages |

## Tests and acceptance checks

### Frontend

```sh
cd frontend
npm ci
npm test
npm run build
```

### Backend

```sh
cd backend
mvn test
mvn package
```

### HTTP contract and WebSocket checks

The backend scripts are opt-in checks against the configured `BASE_URL`. The contract check creates test users and can create a demo delivery; do not run it against production without understanding those side effects.

```sh
cd backend
npm ci
BASE_URL=http://localhost:8080 ADMIN_EMAIL=admin@example.test ADMIN_PASSWORD='your-admin-password' npm run contract
```

The multi-client check defaults to 50 connections and a 1,000 ms maximum measured DB-createdAt-to-receive latency. It waits for deliveries and tests reconnect replay; run it only against an environment where that test load is appropriate.

```sh
cd backend
npm ci
BASE_URL=https://your-service.example CLIENTS=50 MAX_LATENCY_MS=1000 npm run ws:check
```

A successful local unit test or a running Render service is not evidence that the 50-client latency target passes. Record the test date, deployment revision, client count, observed latency, and any sequence gaps when reporting acceptance.

## Operational notes

- If a client shows an old cycle after a backend database reset, hard-refresh the browser. The app does a full ball-history sync on initial load, then resumes incremental replay from the current sequence.
- If the Render service returns 502, check runtime logs for the first startup exception and confirm `/api/health` returns 200. Redis listener startup requires valid Redis settings whenever `REDIS_ENABLED=true`.
- A `Pruned completed match cycle ...` log appears only when the retention job actually removes an eligible old cycle. No such log can simply mean no older cycle has summaries for both innings.
- The generated Spring Security password warning is not the app's JWT auth flow; configure `JWT_SECRET`, the admin bootstrap variables, and production secrets correctly.
- Use the local frontend dev server for rapid UI iteration. The Docker full-stack build regenerates Vite assets under `backend/src/main/resources/static/` before creating the JAR.

## Walkthrough prompts

### How does reconnect catch-up work?

The client keeps the last accepted ball `seq` and connects to `/ws?matchId=demo&since=N`. The server registers the session before querying PostgreSQL, queues every stored ball after `N`, and buffers deliveries committed during that replay. It drains the buffer in sequence before switching to live mode. The browser also detects a sequence gap and requests the REST replay endpoint. Redis is for cross-instance delivery, not historical replay.

### How does Ask avoid invented statistics?

Ask loads structured facts from PostgreSQL for the active cycle, rejects unsupported or out-of-scope question types, passes only those facts to the model, checks the answer's numeric claims against the supplied facts, and returns a safe refusal if scope, facts, provider response, or validation is inadequate. The model is not treated as a statistics database.

### What breaks first at 100,000 fans?

That scale has not been demonstrated by this project. Likely pressure points are per-instance WebSocket memory/connection limits, fan-out and Redis throughput, database load during replay, reconnect storms, and bounded background AI work. Validate the first limit with load tests and metrics, then scale socket instances and isolate fan-out/replay capacity before making a capacity claim.

## Scope and honesty

Krikbuzz Live implements the requested feature set as a demo match centre. It does **not** ingest official live cricket data. The simulator is synthetic by design. Redis/Kafka/Groq/Web Push require working external service credentials and are environment-dependent. The architecture includes scale-out paths, but sub-second delivery to 50 clients and operation at 100,000 fans must be measured, not assumed.
