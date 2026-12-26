# KrikBuzz Live backend with Redis and Kafka

## Event architecture

PostgreSQL remains the authoritative store for users, sequenced balls, predictions, and chat. Redis Pub/Sub distributes committed ball, commentary, leaderboard, and public-chat events across backend instances. Redis also owns the shared five-messages-per-ten-seconds chat limiter when enabled. Each instance fans received events to only its own WebSocket clients. The existing WebSocket replay reads committed ball rows from PostgreSQL, so Redis Pub/Sub is a low-latency fanout layer rather than the durable replay source.

Kafka is an optional public-chat event stream. Each accepted, persisted chat message is emitted to `krikbuzz.public-chat` with the match id as its key. It is useful for moderation analytics, archival consumers, and future notification workers. PostgreSQL remains the source of truth, and the UI's immediate chat delivery uses Redis. Kafka producer failure is logged and does not undo a chat message already committed to PostgreSQL.

The one-node Docker Compose file is for local development only. A production Kafka cluster needs multiple brokers, replication factor greater than one, authentication, TLS, quotas, monitoring, and a deployment-specific advertised listener. Redis production should use a managed or highly available deployment with authentication/TLS and network isolation. Flyway V3 creates push subscriptions; V4 creates innings summaries.

## Start local data services

From this backend folder:

```sh
docker compose -f docker-compose-realtime.yml up -d
```

This starts PostgreSQL, Redis, and single-node KRaft Kafka. Wait for their health checks before starting Spring Boot.

## Start the backend with distributed fanout and Kafka chat events

Use Java 17+ and Maven. On macOS/Linux:

```sh
export DATABASE_URL=jdbc:postgresql://localhost:5432/krikbuzz
export DATABASE_USERNAME=postgres
export DATABASE_PASSWORD=postgres
export JWT_SECRET='replace-with-a-random-secret-at-least-32-bytes-long'
export ADMIN_EMAIL=admin@example.test
export ADMIN_PASSWORD='replace-with-a-strong-admin-password'
export REDIS_ENABLED=true
export REDIS_HOST=localhost
export REDIS_PORT=6379
export KAFKA_CHAT_ENABLED=true
export KAFKA_BOOTSTRAP_SERVERS=localhost:9092
mvn spring-boot:run
```

The simulation scheduler is enabled by default and writes one ball every three seconds. With Redis enabled, a lease ensures only one Render instance runs the scheduled demo at a time. Set `SIMULATOR_ENABLED=false` to disable it. The Groq key is optional for this local boot; provide `GROQ_API_KEY` to enable the configured AI paths.

## Render environment variables

Set these on the Spring Boot web service; use the internal hostnames/URLs supplied by your providers.

| Variable | Purpose |
| --- | --- |
| `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD` | Existing PostgreSQL service |
| `JWT_SECRET` | Random secret of at least 32 bytes |
| `ADMIN_EMAIL`, `ADMIN_PASSWORD`, `ADMIN_NAME` | Admin bootstrap configuration |
| `REDIS_ENABLED=true` | Enables cross-instance realtime fanout, distributed simulator/match locks, and shared chat limiting |
| `REDIS_HOST`, `REDIS_PORT`, `REDIS_USERNAME`, `REDIS_PASSWORD` | Managed Redis connection |
| `REDIS_SSL_ENABLED` | Set `true` if the Redis provider endpoint requires TLS |
| `KAFKA_CHAT_ENABLED=true` | Enables publishing persisted public chat events to Kafka |
| `KAFKA_BOOTSTRAP_SERVERS` | Provider bootstrap host(s), comma separated |
| `KAFKA_SECURITY_PROTOCOL`, `KAFKA_SASL_MECHANISM`, `KAFKA_SASL_JAAS_CONFIG` | Optional managed Kafka TLS/SASL configuration |
| `GROQ_API_KEY` | AI commentary, moderation, Ask, and innings summaries |
| `VAPID_PUBLIC_KEY`, `VAPID_PRIVATE_KEY`, `VAPID_SUBJECT` | Web Push signing and browser subscription key |

Generate a Web Push keypair using `npx web-push generate-vapid-keys`; put the public key and private key into Render environment variables separately. Never commit the private VAPID key or Kafka credentials. Pre-create the Kafka topic `krikbuzz.public-chat` with the provider because hosted Kafka may not grant topic-creation permissions. Use a managed Redis endpoint reachable by all app instances.

To run the backend without Redis/Kafka, leave `REDIS_ENABLED` and `KAFKA_CHAT_ENABLED` unset or set them to `false`. The original in-process WebSocket fanout and in-memory rate limiter remain available in that mode.

## Public chat event

Kafka topic: `krikbuzz.public-chat`.

- Key: match id, for example `demo`
- Value: JSON chat view with id, matchId, userId, display name, text, and createdAt
- Emitted after PostgreSQL commit
- Delivery is asynchronous and best effort; the committed chat row remains authoritative if Kafka is unavailable

Redis channel: `krikbuzz:realtime`.

Redis payloads contain either a sequenced ball or a typed realtime event. Redis messages are not retained. On reconnect, the WebSocket `since` cursor replays stored balls from PostgreSQL in increasing sequence order.

## Local verification checklist

1. `mvn test`
2. From the complete project with `backend/` beside `frontend/`, run `mvn -Pfull-stack package` to rebuild the UI and package the Spring Boot jar. From a standalone backend folder, `mvn package` builds the backend using the already-included static UI.
3. Start Compose and the application with both feature flags enabled.
4. Check `GET /api/health` and signup/login with the existing API contract.
5. Connect two WebSocket clients to separate application instances and confirm both see a new ball and public chat event.
6. Produce six chat messages rapidly for one authenticated user across the two instances; the sixth should return HTTP 429.
7. Read `krikbuzz.public-chat` with a Kafka consumer and check the record key is `demo`.
8. Disconnect a WebSocket client, wait for multiple balls, reconnect with its prior `since` cursor, and verify all missed balls arrive in order.
9. Run a multi-instance load test before claiming the one-second/50-client target.

The backend source and unit tests compile, all backend unit tests pass, and `mvn package -DskipTests` succeeds in this workspace using Java 21. PostgreSQL, Redis, Kafka, Groq, push-provider delivery, and the multi-instance load checks were not run here.
