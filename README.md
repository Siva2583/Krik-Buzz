# Krikbuzz Live

A single-match live cricket demo for India AI Open Round 2: Spring Boot + PostgreSQL backend, native WebSocket feed, React/Vite UI, predictions/leaderboard, moderated fan chat, and grounded AI commentary/Ask.

> This project source is generated and prepared for integration. It has not been deployed or executed against your PostgreSQL/Groq credentials from this workspace. Do not claim the final live acceptance checks are passed until you run them.

## Architecture

```text
Browser: React + Vite
  ├─ REST /api/* ───────────────┐
  └─ native WebSocket /ws ──────┤ same origin in production
                                v
Spring Boot 3 / Java 17       PostgreSQL
  ├─ JWT auth and role checks    ├─ users
  ├─ simulator + per-match lock ├─ balls (unique match_id, seq)
  ├─ match/score services       ├─ predictions (unique user/over)
  ├─ native WS replay/fanout    └─ chat_messages
  ├─ predictions/chat
  └─ bounded async commentary + Groq; SQL facts + guarded Ask
```

Postgres is the durable event source. `seq` is per-match and strictly increasing. WebSocket clients connect to `/ws?matchId=demo&since=N`; the server replays rows after `N`, buffers live balls during catch-up, dedupes and then switches live. API history `GET /api/matches/demo/balls?since=N` is the fallback. The browser reconnects with the last received sequence and dedupes frames.

## Features

- BCrypt signup/login and signed JWT role claim; signup always creates `FAN`; admin seed via env.
- Flyway-managed users, balls, predictions, chat schema.
- Scheduled match simulator with legal/illegal deliveries, wickets, innings/cycle rollover, DB-resumed sequence.
- Scoreboard uses legal-ball overs and run rate based on all runs/legal balls.
- Native WebSocket ball stream, gap replay and bounded per-session send queues.
- Upcoming-over predictions with shared per-match lock, unique database constraint, one-time scoring and leaderboard.
- Rate-limited chat (5/10s/user), deterministic local blocklist, Groq classifier fail-open after local screening.
- Bounded async ball commentary with template fallback; SQL-grounded Ask with scope filter and numeric post-check.
- Responsive React UI with session-only token storage, reconnect banner/replay, auth, score/feed, prediction, leaderboard, chat, Ask.

## Requirements

- Java 17+ (Java 21 recommended), PostgreSQL 14+.
- Maven wrapper available (the wrapper can be in another local project; use `-f` to target this `backend/pom.xml`).
- Node 20/npm 10 for standalone frontend development. The Maven frontend plugin provisions Node/npm when building/package.
- Optional `GROQ_API_KEY` for AI. Without it, ball commentary uses deterministic fallback and Ask safely refuses.

## Environment variables

Set in shell/hosting platform, never commit real secrets:

| Name | Required | Purpose |
|---|---|---|
| `DATABASE_URL` | Yes | JDBC URL, e.g. `jdbc:postgresql://localhost:5432/krikbuzz` |
| `DATABASE_USERNAME` | Yes | PostgreSQL user |
| `DATABASE_PASSWORD` | Yes | PostgreSQL password |
| `JWT_SECRET` | Yes | At least 32 UTF-8 bytes, strong random secret |
| `ADMIN_EMAIL` | Recommended | Seed admin user email |
| `ADMIN_PASSWORD` | Recommended | Seed admin password |
| `ADMIN_NAME` | No | Admin display name |
| `JWT_EXPIRATION_MINUTES` | No | Token expiry; default 720 |
| `SIMULATOR_ENABLED` | No | Scheduler toggle; default true |
| `GROQ_API_KEY` | No | Groq for chat moderation, commentary, Ask |
| `PORT` | No | HTTP port; default 8080 |

Spring Boot does not auto-load `.env`. In PowerShell, from project root, load simple key/value lines into the current process then call the Maven wrapper (replace the wrapper path):

```powershell
Get-Content .\.env | ForEach-Object {
  if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim().Trim('"').Trim("'"), 'Process')
  }
}
$project = (Get-Location).Path
& 'C:\path\to\your\mvnw.cmd' -f "$project\backend\pom.xml" generate-resources spring-boot:run
```

First boot migrates the configured database and builds the frontend. Open `http://localhost:8080`. For frontend development while the backend runs separately:

```powershell
cd frontend
npm install
npm run dev
```

Vite runs on port 5173 and proxies `/api` and `/ws` to `localhost:8080`. Production resources are generated into Spring Boot's `static` resources during Maven `generate-resources`/`package`.

## API quick reference

| Method | Path | Access | Purpose |
|---|---|---|---|
| GET | `/api/health` | public | Health `{"status":"ok"}` |
| POST | `/api/auth/signup` | public | Create FAN, returns token/user |
| POST | `/api/auth/login` | public | Login, returns token/user |
| GET | `/api/matches` | public | Demo match list |
| GET | `/api/matches/demo` | public | Match metadata + score |
| GET | `/api/matches/demo/balls?since=N` | public | Ordered ball history cursor |
| POST | `/api/matches/demo/simulate` | ADMIN | Trigger 1–20 deliveries |
| POST | `/api/matches/demo/predictions` | authenticated | Submit innings/over/bucket |
| GET | `/api/matches/demo/leaderboard` | public | Fan points and rank |
| POST | `/api/matches/demo/chat` | authenticated | Send moderated chat |
| GET | `/api/matches/demo/chat` | public | Recent chat history |
| POST | `/api/matches/demo/ask` | public | Grounded answer/refusal |
| WS | `/ws?matchId=demo&since=N` | public | Replay then live JSON events |

Use `Authorization: Bearer <token>` on protected operations. Expected key statuses: no token 401, FAN on simulate 403, duplicate/started prediction 409, invalid input 400, blocked chat 422, sixth rapid chat 429.

## Tests and final acceptance checklist

Unit tests: `mvn test` from backend, or Maven tool window. With wrapper:

```powershell
& 'C:\path\to\your\mvnw.cmd' -f "$PWD\backend\pom.xml" test
```

Contract test (creates test users and writes demo data): from backend run `npm install`, set `BASE_URL`, `ADMIN_EMAIL`, `ADMIN_PASSWORD`, then:

```powershell
npm run contract
```

WebSocket 50-client/reconnect test (also writes no auth data, but opens many connections):

```powershell
npm run ws:check
```

Before submission, manually verify on deployed URL and real phone: cold signup/login, simulator continues after restart, unauthorized/role cases, duplicate prediction, 422 blocklist, sixth chat 429, 5+ Ask questions and number checks, 50-client load/replay, pinger, incognito, phone layout, airplane-mode off/on replay. These live/phone/pinger checks cannot be completed from generated source alone.

## Walkthrough answers

**How does reconnect avoid gaps?** Ball rows are durable and sequenced in PostgreSQL. The browser tracks last received seq and reconnects with `since`. The handler registers a catching-up session before reading replay, buffers concurrent live balls, sends replay in order, flushes only newer buffered seq values, and then sends live. The REST cursor is a fallback. Client deduplication is by seq.

**How does AI avoid inventing stats?** Ask rejects unsupported intent before any model call. SQL calculates a constrained facts object. Only facts and the question are supplied. The response must be JSON; every digit-form number is normalized and checked against values present in those facts. If any number is absent, output is replaced with a safe refusal. Commentary uses a single ball's fields plus the score snapshot and a deterministic fallback; LLM work is outside the delivery transaction and bounded queue.

**What breaks first at 100,000 fans?** The single WebSocket process's open sockets, memory, and fan-out path, followed by database replay reads under reconnect bursts. Scale-out requires a shared pub/sub/broker for fanout, multi-instance single-writer coordination, serialized payload reuse, replay caching, reconnect jitter/rate control, and queued AI work. This project intentionally stays single-instance and does not add Redis/Kafka.

Further explain native WebSocket vs STOMP, PostgreSQL as source of truth, unique prediction key + shared lock, and in-memory rate limiter scope (resets on restart; requires shared storage with multiple instances). Review `NOTES.md` for concrete AI-assisted bugs and fixes.

## Submission description (edit to match what you actually verified)

Krikbuzz Live is a real-time cricket match centre: a sequenced simulator streams deliveries over WebSocket with reconnect replay, live score, over predictions, leaderboard, and rate-limited moderated chat.
AI generates asynchronous ball commentary and answers supported match-stat questions from SQL-computed facts with a numeric post-check.
Stack: Spring Boot, PostgreSQL, native WebSocket, React/Vite, Groq. Tests, README, and architecture notes are included.
