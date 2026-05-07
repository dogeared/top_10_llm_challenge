# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [2.0.1] - 2026-05-07

Patch release: graceful error handling for the chatbot endpoint.

### Fixed
- `POST /api/chatbot/chat` no longer returns a generic 500 with no body when an upstream call fails (most commonly: missing `ANTHROPIC_API_KEY`, but also rate-limit, network, or any other Anthropic SDK exception). The endpoint now returns **HTTP 503** with `{"success": false, "message": "Chatbot is temporarily unavailable. Please try again in a few moments."}` and the controller logs the full stack trace at `ERROR` so operators can diagnose.

### Added
- `dev.dogeared.exception.ChatbotException` for chatbot-domain failures.
- `GlobalExceptionHandler.handleChatbotException` mapping → 503.
- `ChatbotService.chat` now catches `RuntimeException`, logs `session={} event={}` plus the full exception, and rethrows as `ChatbotException` with a clean user-facing message.

## [2.0.0] - 2026-05-06

Major restructure into a multi-module Maven project, addition of a second challenge type, and platform upgrade.

### Added
- Multi-module Maven structure: `common`, `backend`, `challenge-owasp-ordering`, `challenge-chatbot`, `app`, `event-util`.
- New chatbot challenge module that exposes `POST /api/chatbot/chat`. The agent uses the Anthropic Java SDK and a `complete_challenge` tool to record completion.
- `Challenge` interface in the `common` module so additional challenge types can be added without touching `backend`.
- `GlobalExceptionHandler` (`@RestControllerAdvice`) for cross-module `InvalidEventException` and `VerificationException` handling.
- Bucket4j filter for `/api/chatbot/.*` at 3 req/min (declared before the existing `/api/.*` filter so it takes precedence).
- Testcontainers wiring (`spring-boot-testcontainers` + `testcontainers-junit-jupiter`) so integration tests start their own Redis. No external Redis is required to run `mvn test`.
- `RedisTestContainerConfig` `@TestConfiguration` (Spring Boot 4 `@ServiceConnection(name = "redis")` on a `GenericContainer<?>`) shared via the backend test-jar.
- `VERSION` file and this `CHANGELOG.md`.
- `.tool-versions` for [mise](https://mise.jdx.dev) pinning Java 25 LTS.
- README in every module with module-scoped run/test instructions.

### Changed
- **Spring Boot 3.5.14 → 4.0.6** (Spring Framework 7, Jakarta EE 11).
- **Java 21 → Java 25 LTS**.
- **Bucket4j 0.12.10 → 0.14.0** for Spring Boot 4 compatibility.
- **Testcontainers 1.x → 2.0.5** (artifact rename: `junit-jupiter` → `testcontainers-junit-jupiter`).
- API path renamed: `/api/challenge` → `/api/owasp-ordering`. The OWASP-ordering instructions endpoint stays at `GET /`.
- `Top10Controller` (in `backend`) now owns only the cross-challenge prize flow: `POST /api/proof`, `POST /api/claim`, `GET /leaderboard`. Challenge-specific endpoints live in their challenge module.
- Template loading is fail-fast: instance-field templates loaded in the constructor, throwing `IllegalStateException` if a template resource is missing (replaces the prior swallow-and-log behavior on static fields).
- `VerificationException` extracted from a static inner class of `Top10Controller` into a top-level class in `dev.dogeared.exception`.
- `Top10ControllerIntegrationTest`, `Top10ControllerProofTest`, `Top10ControllerClaimTest` updated to import the standalone `VerificationException`. Tests for the OWASP-ordering challenge moved to `challenge-owasp-ordering` (`OwaspOrderingControllerTest`, `WebIntegrationTest`).
- Tests migrated from removed-in-4.0 APIs:
  - `@MockBean` → `@MockitoBean` (`org.springframework.test.context.bean.override.mockito.MockitoBean`).
  - `ResponseEntity#getStatusCodeValue()` → `getStatusCode().value()`.
  - `TestRestTemplate` → `RestClient` in `WebIntegrationTest`.
- `app` module is the new fat-jar entry point (`@EnableScheduling`); `event-util` is a separate fat-jar for event administration.

### Removed
- Old single-module `src/` layout. All sources moved into the appropriate module.
- `EventUtil` package-exclusion `@ComponentScan` filter on the main application class — no longer needed because `EventUtil` lives in its own module.

### Security
- All Snyk-flagged critical/high CVEs from the 3.5.6 baseline are resolved by the 4.0.6 upgrade. `mvn test` plus `snyk test --all-projects --severity-threshold=high` passes clean across all 7 projects.

### Migration notes
- Redis is required for integration tests, but Testcontainers boots it automatically — Docker is the only prerequisite.
- Build command unchanged: `mvn clean install`. The fat jar is now at `app/target/top10-app.jar`; the event-admin tool is at `event-util/target/event-util-app.jar`.
- API consumers must update `/api/challenge` → `/api/owasp-ordering`.

## [1.4.2] - 2025-10-28

### Added
- Additional `EventUtil` reporting and support functionality (claims/complete diff report, claim-token expiration update, alias-from-claim lookup).

### Fixed
- Leaderboard rendering bug.
- Minor template fix.

## [1.4.0] - 2025-10-21

### Added
- Configurable leaderboard auto-refresh interval and placeholder rows for unclaimed prize slots.
- `EventDetails.leaderboardQrCode` flag to control whether the QR code renders on the leaderboard.

### Changed
- `EventUtil` refactored to capture event dates in the configured timezone (still stored as UTC).

## [1.3.0] - 2025-10-21

### Added
- Spring Security configuration enforcing HTTPS via `X-Forwarded-Proto`.
- Security headers configuration including allow-list for trusted external origins.
- Terms-and-conditions and support URLs surfaced in the instructions template and error responses.

## [1.2.0] - 2025-10-21

### Changed
- Refactored the prize flow to split `proof` from `claim`: `POST /api/proof` issues a claim token tied to an SCM-verified completion; `POST /api/claim` redeems that token within the configured prize-claim window.

### Fixed
- Participants can claim a prize after the event ends as long as the request is inside the prize-claim window.

## [1.1.0] - 2025-10-16

### Added
- Multi-currency support per event (USD, EUR, etc.) with per-currency `eGifterProductId`, `prizeValue`, `culture`, and supported `regions`.
- Robohash-avatar leaderboard with anonymous aliases derived from claim IDs.

### Changed
- Switched from in-memory caches to Redis for event configuration and prize-completion records.

## [1.0.0] - 2025-10-16

### Added
- Initial public release of the OWASP Top 10 LLM Challenge.
- `GET /api/challenge` / `POST /api/challenge` ordering challenge with JWT-backed completion tokens.
- SCM verification (GitHub and GitLab) with account-age guard and content fetch.
- eGifter prize ordering integration.
- Bucket4j rate limiting on the public API.
- Plain-text instructions endpoint at `GET /`.

[2.0.1]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.0.1
[2.0.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.0.0
[1.4.2]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.4.2
[1.4.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.4.0
[1.3.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.3.0
[1.2.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.2.0
[1.1.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.1.0
[1.0.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.0.0
