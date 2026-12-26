# Day 7 — Submission checklist (manual actions remain)

This file cannot submit the competition entry or verify a deployment. Complete each item yourself after deployment and tests.

- [ ] Open deployed URL in incognito on desktop and phone.
- [ ] Complete signup, login, watch balls, predict, chat, and Ask end-to-end.
- [ ] Confirm `/api/health`, WebSocket replay, PostgreSQL persisted sequence, and uptime pinger.
- [ ] Verify fan gets 403 on `/simulate`, missing token gets 401, duplicate/started prediction 409, abusive chat 422, sixth rapid chat 429.
- [ ] Run 50-client test and reconnect test against final deployed URL; record actual results.
- [ ] Check restart: seq resumes, no duplicates, leaderboard unchanged.
- [ ] Confirm public repo/README, `.env` ignored, no secrets in repository history, and meaningful commits over at least five days.
- [ ] Ask a friend to use the phone UI cold; record confusion and fix only after testing.
- [ ] Test airplane mode for 20 seconds and recovery/replay.
- [ ] Read submission text aloud and edit it to state only features that are actually live and tested.
- [ ] Submit repo/live URLs and description through the competition portal; links may lock after submission.
- [ ] Rehearse 20-minute walkthrough and arrange laptop/camera/mic/power.

Do not represent unchecked items as complete. Hosting provider was not specified in the roadmap attachment; deployment/pinger configuration still has to be done in the selected platform.
