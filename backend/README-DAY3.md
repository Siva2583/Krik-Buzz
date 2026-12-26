# Krikbuzz Live — Day 3 backend

Complete Day 3 backend folder: includes Day 1 and Day 2 functionality plus predictions, scoring/leaderboard, fan chat, rate limiting, and moderation. Replace your existing `backend` folder only; keep the project-root `.env` and other project files. No frontend folder is included.

## Day 3 implemented

### Predictions / scoring
- Flyway `V2__predictions_and_chat.sql` adds predictions and chat tables plus uniqueness/index constraints.
- `POST /api/matches/demo/predictions` requires login. JSON: `{"innings":1,"over":0,"bucket":"0-5"}`. Supported buckets are exactly `0-5`, `6-10`, `11+`.
- Prediction lock shares the simulator's per-match mutex; the transaction keeps that lock until commit/rollback. Server rejects a started over, non-current innings, invalid range, and a duplicate with 409. Bucket/range validation returns 400.
- At the 6th legal ball, all runs including extras in that over are summed. Each outstanding prediction gets 10 exact, 3 adjacent, 0 otherwise, and is marked scored once. Leaderboard sums points, ties ordered by earliest scored prediction. `GET /api/matches/demo/leaderboard` is public.
- WebSocket receives a `type: leaderboard` event after scoring.

### Fan chat / moderation
- `POST /api/matches/demo/chat` requires a bearer token and JSON `{"text":"Go team!"}`. Text is trimmed; empty or over 300 characters is 400.
- Sliding in-memory window allows 5 messages per user per 10 seconds; the 6th is 429.
- Deterministic local blocklist runs before the Groq classifier. Blocked messages are 422 even when no Groq key is configured.
- With `GROQ_API_KEY`, Groq moderation uses a 3-second request timeout. If unavailable/times out or returns a non-success response, a message passing the local blocklist is allowed (roadmap fail-open rule). Never log or commit the key.
- Saved messages broadcast after database commit as `{"type":"chat","message":{...}}`. Public `GET /api/matches/demo/chat` returns up to 50 recent messages in chronological order.

## Environment

Keep your Day 1 variables unchanged: `DATABASE_URL`, `DATABASE_USERNAME`, `DATABASE_PASSWORD`, `JWT_SECRET`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`. Optional `GROQ_API_KEY` enables LLM moderation. `.env` is not loaded automatically; load variables into the process that launches Maven as explained in your local instructions. V2 migration runs automatically at startup. Do not delete Flyway history or edit V1 for an existing database.

## Commands / smoke tests

Launch the backend as before, using your existing Maven wrapper against `backend/pom.xml`. Then:

```powershell
# logged-in user token from signup/login
curl.exe -i -X POST http://localhost:8080/api/matches/demo/predictions -H "Authorization: Bearer TOKEN" -H "Content-Type: application/json" -d '{"innings":1,"over":0,"bucket":"6-10"}'
curl.exe http://localhost:8080/api/matches/demo/leaderboard
curl.exe -i -X POST http://localhost:8080/api/matches/demo/chat -H "Authorization: Bearer TOKEN" -H "Content-Type: application/json" -d '{"text":"Come on India!"}'
curl.exe http://localhost:8080/api/matches/demo/chat
```

Expected checks: duplicate prediction or started-over prediction is 409; invalid bucket is 400; no token on POST is 401; abusive blocklist message is 422; six quick chat posts from one user produce 429 on the sixth. Once an over completes, verify points and leaderboard against manual over-run arithmetic. Chat and leaderboard WebSocket event types are emitted after their respective commits.

Unit tests cover 5/6 and 10/11 bucket boundaries, exact/adjacent scoring, invalid bucket labels, and independent per-user rate windows. Run `mvn test` (or IntelliJ Maven `test`). The included Day 2 `scripts/ws-load-test.js` is retained.

## Important constraints and verification status

The shared lock/rate limiter are process-local as scoped in the roadmap; deploy one instance. The lock is registered for release after transaction completion to keep the simulator and prediction lock boundary race-safe. This source has not been compiled or run in the user's environment; run tests and startup against PostgreSQL and report the first error for targeted debugging. Groq fail-open means provider outages do not block chat after local blocklist screening.
