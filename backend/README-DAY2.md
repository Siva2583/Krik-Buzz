# Krikbuzz Live — Day 2 backend

This is a complete replacement backend folder built on Day 1. It adds realistic delivery outcomes (runs, wides, no-balls, byes, wickets), innings/cycle rollover, scoreboard calculations, and native JSON WebSockets with reconnect replay.

## Day 2 features

- Delivery stream with per-match increasing persisted sequence; scheduler every 3 seconds.
- Wides and no-balls are illegal deliveries. Legal-ball overs are represented as `overNo` (zero-based) plus `legalBallNo` (1–6); an illegal delivery retains the legal-ball count and remains in the correct over.
- Innings end at 20 overs or 10 wickets. The next delivery begins innings two; after innings two a new cycle begins. Sequence does not reset.
- `GET /api/matches/demo` includes score. Runs include bat runs and extras; run rate uses all runs divided by legal balls and displays legal overs (`5.5`, not `5.9`).
- `GET /api/matches/demo/balls?since=N` returns persisted balls with greater sequence in order.
- Native WebSocket endpoint `/ws?matchId=demo&since=N`. Plain JSON ball envelope is `{ "type":"ball", "seq":1, "ball":{...} }`. On connect it replays persisted balls after `since`, buffers incoming live balls during catch-up, deduplicates by sequence, then sends live frames. Each client has a bounded queue; slow consumers are closed rather than allowed to block other clients. The server sends WebSocket ping frames every 25 seconds; browser/WebSocket clients normally answer with pong automatically.
- Simulator and administrator-triggered simulation share a per-match JVM lock. Broadcast occurs after database transaction commit.

## Keep your existing configuration

Use the same PostgreSQL database and environment variables described in your Day 1 README. No new environment variables or services are required. Keep the same `JWT_SECRET` value locally (never publish it); the Flyway V1 schema remains compatible, and this Day 2 version adds no database schema migration.

## Run in IntelliJ / Maven Wrapper

From a terminal at the project root where `.env` is stored, load its simple key=value entries into the PowerShell process, then run the Maven wrapper you already have. Substitute the actual existing wrapper path:

```powershell
$project = (Get-Location).Path
Get-Content .\.env | ForEach-Object {
  if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim().Trim('"').Trim("'"), 'Process')
  }
}
& 'C:\path\to\your\mvnw.cmd' -f "$project\backend\pom.xml" spring-boot:run
```

Or import `backend/pom.xml` into IntelliJ and run the `spring-boot:run` Maven goal with the environment variables passed to that run process.

## Verify endpoints

```powershell
curl.exe http://localhost:8080/api/health
curl.exe http://localhost:8080/api/matches/demo
curl.exe 'http://localhost:8080/api/matches/demo/balls?since=0'
```

After waiting, the newest ball sequence should advance. Stop and restart the backend, then query the feed: sequence must continue from PostgreSQL. For websocket verification use a WebSocket client (e.g. `wscat`) to connect to `ws://localhost:8080/ws?matchId=demo&since=0`; expect ordered JSON ball frames.

Admin POST remains `POST /api/matches/demo/simulate`, bearer-authenticated, body `{"count":2}`. Scheduled and manual deliveries both write to the same feed.

## Tests and verification status

Run `mvn test` from this backend folder, or invoke the `test` Maven goal in IntelliJ. The scoreboard unit tests verify wides do not count toward over completion and run rate uses legal balls. Existing Day 1 tests are retained. This workspace has Java but no Maven installation and no access to your PostgreSQL database, so the backend was not compiled or executed here. Please run the tests and share any compile/startup failure so it can be debugged accurately.

## Constraints / known scale

This implementation follows the roadmap's single-instance scope. The lock is process-local; do not run multiple backend replicas against the same match until a distributed single-writer mechanism is designed. The recent ball retrieval currently queries the complete history, which is acceptable for the small Day 2 demo but should be paginated/index-queried at larger scale.
