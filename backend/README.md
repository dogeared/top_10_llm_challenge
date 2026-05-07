# backend

Shared backend infrastructure for every challenge module: services (token, SCM verification, eGifter, Redis), models, configuration, security, and the cross-challenge prize endpoints.

## What lives here

- `controller/Top10Controller` — `POST /api/proof`, `POST /api/claim`, `GET /leaderboard`. The challenge-specific endpoints live in their respective challenge modules.
- `controller/GlobalExceptionHandler` — `@RestControllerAdvice` for `InvalidEventException` and `VerificationException` across all modules.
- `service/*` — `TokenService` (JWT), `EventService` (Redis-backed event details), `ChallengeCache`, SCM validation (GitHub + GitLab), eGifter ordering, alias generation, etc.
- `config/*` — Spring Security (HTTPS enforcement), security headers, rate-limiting properties, Redis, Jackson, eHcache.
- `exception/*` — `InvalidEventException`, `VerificationException`.
- `src/main/resources/application.yml` — the canonical runtime configuration consumed by `app` and `event-util`.

## Build

```bash
mvn -pl backend -am install
```

This module produces both the regular jar and a **test-jar** so that downstream modules (`challenge-owasp-ordering`, etc.) can reuse `TestEventConfiguration`, `TestSecurityConfig`, and `RedisTestContainerConfig`.

## Test

Backend integration tests use Testcontainers to start a real Redis instance per JVM. Docker must be running.

```bash
# Run only this module's tests
mvn -pl backend test
```

Notable test classes:

- `controller/Top10ControllerProofTest` — unit tests with Mockito mocks.
- `controller/Top10ControllerClaimTest` — unit tests for the claim endpoint.
- `controller/Top10ControllerIntegrationTest` — `@SpringBootTest` round-trip with Redis.
- `service/TokenServiceIntegrationTest` — JWT/token flows against Redis.
- `service/ChallengeCacheTest` — Redis-backed cache.
- `service/GitHubSCMUserValidationServiceIntegrationTest` — hits the real GitHub API; many tests are `@Disabled` to avoid rate-limit flakes.

## Running standalone

This module is **not** a runnable jar. Start the application via the [`app`](../app/README.md) module.
