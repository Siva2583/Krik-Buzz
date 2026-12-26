# AI/development notes — Krikbuzz Live

These are concrete mistakes or gaps from the AI-assisted implementation/debugging process and the correction made. Add your own observations while building; only claim issues you actually experienced and understood during the walkthrough.

1. **WebSocket broadcast refactor left a stale `ball` reference.** The generic broadcast helper had been changed to accept an event map but still referred to a `ball` local. IntelliJ correctly reported unresolved symbols. Fixed by separating the ball-specific sequence/buffer path from generic chat/leaderboard event queuing in `BallWebSocketHandler`.
2. **Simulator mutex was initially released before the Spring transaction committed.** The method-level `@Transactional` proxy commits after the method body returns, so unlocking in a `finally` could allow a second simulator invocation to read the old max sequence. Fixed by registering lock release in transaction `afterCompletion` and sharing the same per-match registry with predictions.
3. **Read access to match detail was not included in the public security matchers.** The detail endpoint was intended to be public, but authorization could still demand a token. Fixed with an explicit public GET matcher for `/api/matches/{id}`.
4. **Leaderboard tie sorting initially used user ID rather than earliest prediction time.** That did not match the roadmap's tie rule. Fixed by summing points and sorting tied totals using the earliest prediction timestamp.
5. **`.env` was treated as if Spring Boot loaded it automatically.** It does not in this setup. Corrected the run instructions to pass values into the process environment or IntelliJ run configuration, and corrected the relative path to `.env` based on the terminal's current directory.
6. **A Maven-wrapper command was suggested even though the generated ZIP did not contain `mvnw.cmd`.** Corrected the instructions to use the user's installed wrapper by absolute path with `-f` pointing to this backend's `pom.xml`.

For the walkthrough, be ready to explain each fix, how you reproduced it, and what test/observation demonstrated the correction. Do not present a listed fix as locally verified until you run the current code yourself.
