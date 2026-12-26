# KrikBuzz frontend redesign handoff

## What changed
- Reworked the visual system into a responsive dark match-centre layout with a refined live-score card, compact anchor navigation, clearer panel hierarchy, keyboard focus states, reduced-motion handling, and layouts for desktop/tablet/mobile.
- Removed the Google Fonts network import so the embedded preview and offline use do not depend on a font CDN.
- Added in-page navigation anchors for Match, Ball by ball, and Fan zone.
- Kept the existing React/Vite architecture, API routes, auth/session behavior, websocket + polling refresh, prediction, chat, Ask, leaderboard, and admin-only simulation controls.
- Did not add unsupported fixtures, series, standings, news, scorecards, or fabricated match content.

## Build
From `frontend/`:

```sh
npm ci
npm run build
```

The Vite build is configured to emit production assets to `backend/src/main/resources/static` for the existing Spring Boot packaging arrangement. The successful build is already included in this archive.

## Local development
1. Start the backend on port 8080 using the project's existing setup.
2. In a separate terminal, run `cd frontend && npm ci && npm run dev`.
3. Open the Vite URL printed in the terminal. The existing Vite proxy forwards `/api` and `/ws` to the backend.

## Verification performed here
- `npm ci` completed successfully; npm reported zero vulnerabilities.
- `npm run build` completed successfully with Vite 6.4.6; 28 modules transformed.
- No backend, database, live websocket, authentication, or user-device runtime test was performed. Please verify those in your own local environment.
