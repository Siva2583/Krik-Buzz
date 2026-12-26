# Krikbuzz Live — Day 4 backend + demo frontend

Day 4 adds non-blocking ball commentary and SQL-grounded Ask, and includes a basic React/Vite live match-centre UI. It retains Days 1–3. This deliverable has `backend/` and `frontend/`; replace the backend folder and add the frontend folder at the project root. Keep your project-root `.env`.

## Day 4 features

- After a committed ball is broadcast, commentary is submitted to a bounded two-worker/100-task executor. Queue rejection, missing Groq configuration, API errors, and timeouts use a deterministic template. Commentary is persisted in `balls.commentary`, returned by ball-history APIs, and sent as WebSocket `{type:"commentary", seq, commentary}`. The hot-path ball broadcast happens before commentary starts.
- Commentary input consists only of the current delivery fields and the scoreboard snapshot captured after that delivery. It asks for one short factual sentence.
- `POST /api/matches/demo/ask` accepts `{"question":"Who is the top scorer?"}`. The endpoint rejects unsupported/out-of-scope questions before calling Groq. Supported questions concern current recorded top scorer, best bowler, totals, run rate, fours, sixes, extras, and innings totals.
- Ask facts are computed from PostgreSQL aggregate queries and sent with the question only. Groq must return JSON `{ "answer": "..." }`. Numeric tokens in the answer are checked against numbers in the facts; unsupported answers become a safe refusal. With no Groq key or an AI failure, Ask returns a safe refusal.
- Basic responsive UI: match score, live ball feed, commentary, login/signup, predictions, leaderboard, moderated chat, Ask panel, and admin simulate control. UI design is intentionally an initial demo, not final UX.
- React Vite production build is copied to `backend/src/main/resources/static`; Maven `generate-resources` builds the frontend before packaging. No separate frontend server is needed in production.

## Local run

Requirements: Java 17+, PostgreSQL, Node 20/npm 10 (Maven's frontend plugin can provision Node for production build), and the existing env vars from Days 1–3. `GROQ_API_KEY` enables commentary/Ask; without it, the live feed still works with commentary templates while Ask returns its safe refusal. Do not share or commit secrets.

If using the Maven wrapper located in another project, load the root `.env` into the current PowerShell process first, then from this project root:

```powershell
$project = (Get-Location).Path
Get-Content .\.env | ForEach-Object {
  if ($_ -match '^\s*([^#][^=]*)=(.*)$') {
    [Environment]::SetEnvironmentVariable($matches[1].Trim(), $matches[2].Trim().Trim('"').Trim("'"), 'Process')
  }
}
& 'C:\path\to\your\mvnw.cmd' -f "$project\backend\pom.xml" generate-resources spring-boot:run
```

The first run downloads Maven dependencies and Node/npm, then builds React into Spring Boot static resources. Open `http://localhost:8080`. For frontend-only development, run backend separately, then from `frontend/`:

```powershell
npm install
npm run dev
```

Open the Vite URL (normally `http://localhost:5173`); its `/api` and `/ws` proxies target the local Spring Boot server at port 8080. To make a distributable jar, run the Maven `package` goal after env setup; the frontend build is bound to Maven `generate-resources`.

## API smoke checks

```powershell
curl.exe http://localhost:8080/api/health
curl.exe http://localhost:8080/api/matches/demo
curl.exe -X POST http://localhost:8080/api/matches/demo/ask -H "Content-Type: application/json" -d '{"question":"How many sixes?"}'
curl.exe -X POST http://localhost:8080/api/matches/demo/ask -H "Content-Type: application/json" -d '{"question":"Who will win?"}'
```

Expected: health `{"status":"ok"}`, match detail includes score; the in-scope Ask response is either fact-grounded or a safe refusal (no Groq key/AI failure); `Who will win?` is refused before database/LLM work. After deliveries, ball history should eventually include saved commentary.

Run `mvn test` from `backend/` (using the wrapper's `-f` option as above). Tests include bucket scoring, rate-window expiry, ask scope rejection, and scoreboard unit tests. AI-provider calls are not needed by the scope rejection tests.

## Important caveats

- Commentary is asynchronous but persistence can occur after the feed event; clients update the matching ball when the commentary event arrives. A process crash between ball commit and background completion means that commentary may not be generated for that delivery; the live ball itself remains durable.
- The executor is bounded and single-instance; it intentionally does not add a queue broker. Groq latency/error never blocks the transaction or delays delivery broadcast.
- The local blocklist is a deterministic first pass; Groq moderation remains fail-open after that pass per roadmap. The UI is a demo and has no final visual design.
- This workspace has not executed Maven, PostgreSQL, Groq, or browser tests. The files are generated and statically reviewed, not runtime-verified. Run locally and report the first error for targeted debugging.
