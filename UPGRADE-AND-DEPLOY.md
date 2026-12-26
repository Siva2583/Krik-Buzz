# KrikBuzz Live product upgrade and deployment

## Added product features

- Mobile match-centre sections use Live, Predict, Fans, and Ask navigation tabs at small widths.
- The score panel stays sticky and shows the current over's ball chips. Fours, sixes, and wickets have distinct restrained motion; reduced-motion preferences are respected.
- The WebSocket client detects sequence gaps and fetches missing persisted balls from the REST cursor endpoint.
- The client stores a small recent score snapshot locally and shows it when the network is unavailable. The service worker caches the app shell and static assets for offline opening.
- Voice Ask uses browser speech recognition where available, and can read answers aloud through browser speech synthesis.
- A VAPID-backed Web Push subscription enables wicket notifications. Users can turn alerts on/off from their signed-in account panel.
- The backend creates and persists three innings highlights when an innings ends, using LLM-generated text validated against the recorded facts and a deterministic factual fallback.
- Redis is used for cross-instance realtime fanout, shared chat throttling, and distributed match/simulator locks.
- Kafka receives persisted public-chat events in `krikbuzz.public-chat`; PostgreSQL remains the authoritative chat store.

## Deployment notes

Keep the existing PostgreSQL service and set the Render environment variables described in `backend/README-REDIS-KAFKA.md`. In particular, set `REDIS_ENABLED=true`, Redis host/port/credentials, `KAFKA_CHAT_ENABLED=true`, Kafka bootstrap/security settings, and VAPID keys if you want background push notifications.

The Flyway migrations run on backend startup. They add `push_subscriptions` and `innings_summaries`; do not hand-edit the existing migration history. The frontend production build writes static files to `backend/src/main/resources/static`.

For Kafka providers that do not allow topic creation, pre-create `krikbuzz.public-chat`. The included Compose file is single-node local development infrastructure, not a production topology.

## Tests and verification

From `frontend/`:

```sh
npm ci
npm test
npm run build
```

From `backend/` with Java 17+ and Maven:

```sh
mvn test
mvn package
```

The frontend has Node built-in unit tests for upcoming-over selection and ordered ball merging. Backend tests cover health, Ask scope/grounding, chat throttling, scoring, prediction buckets, innings summaries, and Redis fanout fallback.

The unit suite and production build have passed in the workspace. No deployed PostgreSQL, Redis, Kafka, Groq, browser push provider, real phone, or 50-client external load test was run here. Validate those provider credentials and multi-instance behavior on Render before advertising the latency target as verified.
