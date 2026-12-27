# Krikbuzz Live — Architecture

> Animated end-to-end event flow: [architecture.svg](architecture.svg)
>
> ![Animated Krikbuzz Live architecture](architecture.svg)

## System boundary

Krikbuzz Live is a single demo-match application. The React/Vite web client reads the score and history over REST, consumes ordered live events over native WebSocket, and sends authenticated actions for predictions, chat, and push subscriptions. Spring Boot owns the match API, simulator, score calculations, replay, business rules, and integrations. PostgreSQL is the durable source of truth.

The simulator generates synthetic India-versus-Australia demo deliveries for match id `demo`; this is not an official cricket-data feed.

## Runtime components

| Component | Responsibility | Durable? |
|---|---|---|
| React/Vite PWA | Match centre, local event merge, sequence cursor, auth UI, predictions, chat, Ask, voice, install/offline shell | Recent offline snapshot only |
| REST controllers | Health, auth, match/ball reads, predictions, leaderboard, chat, Ask, summaries, push, admin simulation | No; delegate to services |
| `SimulatorService` | Scheduled delivery about every 3 seconds; increments match sequence; commits delivery before fan-out | Balls are persisted in PostgreSQL |
| `ScoreboardService` | Computes runs, wickets, legal balls, overs, and run rate for active cycle/innings | Derived from persisted balls |
| `BallWebSocketHandler` | Registers client, replays records after `since`, buffers concurrent balls, drains in order, then streams live frames | No; PostgreSQL is replay source |
| `RealtimeFanout` | Local broadcast or optional Redis Pub/Sub broadcast for balls and match events | Redis is not durable |
| Prediction / chat services | Enforce prediction lock/uniqueness and scoring; persist moderated chat and enforce rate limit | PostgreSQL |
| AI services | Async commentary, grounded Ask, moderation, innings highlights; deterministic/refusal fallbacks | Commentary and summaries are stored; prompts are not the source of truth |
| Retention scheduler | Prunes older completed cycles only after summaries for both innings exist | Deletes only old balls, predictions, summaries |
| Kafka publisher | Publishes accepted public-chat events after database commit | Stream is optional; not used for ball replay |
| Web Push | Sends VAPID-signed wicket notices to stored browser subscriptions | Subscription data is stored; delivery depends on provider/browser |

## Ball event lifecycle

1. The simulator selects the next cycle and innings from the latest persisted ball, calculates the delivery's over and legal-ball position, assigns a monotonically increasing `seq`, and saves the ball inside a database transaction.
2. After commit, the application fans out the ball. With Redis enabled, Pub/Sub carries it between instances; otherwise a local fan-out bean is used.
3. A live ball frame has the form `{ "type": "ball", "seq": N, "ball": { ... } }`.
4. On WebSocket connect, the server registers the client before querying history. It enqueues all stored balls with `seq > since`, buffers balls committed during that query, drains them in order, and then switches to live mode.
5. The client merges by `seq`, rejects duplicates, detects gaps, and requests the existing REST replay endpoint. It full-syncs history on initial load so an offline snapshot cannot permanently pin a cursor ahead of the server.
6. Commentary runs asynchronously after commit. A slow/unavailable model does not gate persistence or ball delivery; a deterministic factual fallback is used.

## Persistence model

All tables are created/updated by Flyway migrations in `backend/src/main/resources/db/migration/`.

| Table | Main fields / role | Key constraints |
|---|---|---|
| `users` | id, email, password hash, display name, role (`FAN`/`ADMIN`) | Unique email; role check |
| `balls` | match id, `seq`, cycle, innings, over, legal-ball number, batter/bowler, runs/extras, legal/wicket flags, commentary | Unique `(match_id, seq)`; indexed match/sequence lookup |
| `predictions` | user, match, cycle, innings, over, bucket, points, scored | Unique one-prediction-per-user-and-over key; user FK |
| `chat_messages` | user, match, text, created timestamp | User FK; indexed recent match chat |
| `push_subscriptions` | user, match, endpoint, browser encryption keys | Unique endpoint; user FK |
| `innings_summaries` | match, cycle, innings totals and three highlights | Unique `(match_id, cycle, innings)` |

Scores are computed from ball records. An over advances only on a legal delivery; wides/no-balls remain recorded events but do not increment the legal-ball count. `overNo` is stored zero-based; the UI prints one-based delivery-over labels. The score format `6.5` means six completed overs plus five legal balls, i.e. the fifth legal ball of over seven.

## Redis and Kafka trade-offs

### Redis

Redis is optional for a single instance. When enabled it provides cross-instance Pub/Sub fan-out, a shared chat sliding-window rate limit, and distributed simulator/match locks. Redis Pub/Sub can lose messages during an outage; PostgreSQL replay repairs client gaps. Redis connectivity must be valid at application startup because the Redis listener container subscribes during startup. For an Upstash endpoint, use the provider's exact host, credentials, port, and TLS requirements.

### Kafka

Kafka receives accepted public-chat events after the database commit, keyed by match id. It is not the ball event log and is not required for durable chat history. The persisted chat row remains authoritative if Kafka publication fails.

## AI boundaries

- **Commentary:** one short factual sentence from the delivery fields and score. It is asynchronous; fallback text exists.
- **Ask:** SQL loads active-cycle facts first. Out-of-scope questions are refused; player questions are checked against known rows; numeric answer claims are checked against supplied facts. If the provider is absent, fails, or the response does not validate, the service returns a refusal.
- **Moderation:** with `GROQ_API_KEY`, chat text is sent to the configured Groq-compatible moderation model; provider failures fail closed. Without a key, only the built-in phrase blocklist is available, not comprehensive AI moderation.
- **Innings summary:** generated from stored innings facts at innings end, with a factual fallback.

See [AI_USAGE.md](AI_USAGE.md) for the provider/model, data sent, guardrails, and limitations.

## Retention policy

`CompletedCycleRetentionService` checks once per minute. It only selects cycles older than the active cycle that have summaries for both innings. Within a transaction it removes those cycles' predictions, balls, and summaries. It does not remove accounts, chat, or push subscriptions, and it preserves all data for the active cycle. A prune log is emitted only when eligible data is actually deleted.

## Security and configuration

- JWT bearer authentication protects writes; role checks are enforced by the backend (including ADMIN-only simulation).
- Passwords are stored as BCrypt hashes.
- Secrets belong in the deployment environment, never in the repository or frontend bundle.
- `.env.example` contains placeholders only. Spring Boot does not automatically load a `.env` file; export variables in the shell or configure them in the hosting provider.
- Push requires the VAPID public/private pair and browser permission. The private key must remain server-side.

## Known trade-offs and open validation

- PostgreSQL provides durable replay; the browser snapshot improves offline startup but is not authoritative.
- The single demo simulator and the current app are not proof of capacity at 100,000 concurrent fans.
- The 50-client / under-one-second acceptance target must be measured using the supplied WebSocket test and a suitable deployed environment.
- Redis multi-instance delivery, real Groq moderation, actual push delivery, and database-pool behavior need integration verification with the target service credentials and plan.
- Hikari pool warnings have appeared under load; inspect database pool limits and traffic before increasing connection counts.