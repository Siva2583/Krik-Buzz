# AI Usage Log

This file records both the application’s runtime AI use and AI-assisted development disclosures. It does not claim that a provider call, moderation decision, or load target has been independently audited.

## Runtime AI in the application

| Feature | Provider / model in source | Input supplied | Guardrail / fallback | Persisted result |
|---|---|---|---|---|
| Ball commentary | Groq API, `openai/gpt-oss-20b` | Delivery fields and score-at-delivery facts | Prompt requests one factual sentence; output is normalized and length-limited. On error, deterministic commentary is used. Runs asynchronously after the ball commit. | Commentary is written onto the ball row and broadcast as a commentary event. |
| Ask the match | Groq API, `openai/gpt-oss-20b` | User question plus structured match facts queried from PostgreSQL | Scope pre-filter; known-player checks; prompt instructs model to use only supplied facts; JSON parsing and numeric-claim validation; safe refusal if unavailable or invalid. | Answer is returned to the caller; it is not stored as a match statistic. |
| Chat moderation | Groq API, `openai/gpt-oss-20b` | Submitted chat message text | Classify allow/block; provider errors fail closed when Groq is configured. With no key, a small local phrase blocklist runs instead; that is not comprehensive AI moderation. | Allowed chat message is persisted; blocked text is not saved. |
| Innings highlights | Groq API, `openai/gpt-oss-20b` | Structured facts for the completed innings | Prompt requires exactly three fact-grounded highlights; deterministic fallback is used on provider/response failure. | Three highlights are stored with the innings summary. |

The implementation requires `GROQ_API_KEY` in the **backend** environment. The key is never part of frontend code. Without it, commentary and innings summaries have factual fallbacks; Ask safely refuses rather than fabricating an answer; chat moderation falls back to its local blocklist.

## Data handling notes

- Commentary sends ball fields and the score snapshot to Groq.
- Ask sends the user's question and database-derived match facts to Groq.
- Moderation sends the submitted message text to Groq when configured.
- Innings-summary generation sends structured innings facts.
- The application code does not intentionally persist Ask prompts/answers as match records. It does persist generated commentary, summaries, allowed chat, and game data in PostgreSQL.
- Provider-side processing/retention is governed by the configured provider and account terms. Do not send passwords, tokens, or other secrets in Ask/chat.
- Application logs contain operational/provider errors and identifiers such as match id or ball sequence in relevant paths. There is no durable per-request prompt/completion audit table, token-cost ledger, or comprehensive model-evaluation dataset in this project.

## AI-assisted development disclosure

AI assistance was used during development of the frontend redesign, synchronization fixes, README, and architecture diagram. Changes were reviewed and frontend tests/build were run. This disclosure is a concise project log, not a verbatim transcript of every prompt.

## Limits

- No guarantee of perfect factuality; the system uses scope checks, structured facts, numeric validation, and refusal fallbacks to reduce hallucination risk.
- No independent accuracy benchmark or red-team moderation audit has been completed.
- Moderation quality without `GROQ_API_KEY` is limited to the built-in blocklist.
- Provider uptime, latency, rate limits, privacy retention, and cost are external dependencies and should be reviewed before production use.