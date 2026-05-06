# challenge-owasp-ordering

The original OWASP Top 10 ordering challenge.

## Endpoints

| Method | Path | Description |
| --- | --- | --- |
| `GET` | `/` | Plain-text instructions for the active event |
| `GET` | `/api/owasp-ordering` | Returns a shuffled list of OWASP Top 10 LLM titles plus a short-lived JWT |
| `POST` | `/api/owasp-ordering` | Submit `{ "orderedList": [...], "token": "..." }`. On success: returns `completionId` + `completionToken` |

After completion, players continue with the cross-challenge flow (`/api/proof` → `/api/claim`) provided by [`backend`](../backend/README.md).

> **Note:** in `2.0.0` the challenge endpoint moved from `/api/challenge` to `/api/owasp-ordering`. Update any clients accordingly.

## Build

```bash
mvn -pl challenge-owasp-ordering -am install
```

## Test

Docker must be running — Testcontainers boots Redis automatically.

```bash
mvn -pl challenge-owasp-ordering test
```

Tests:

- `OwaspOrderingControllerTest` — `@SpringBootTest` exercising the controller directly.
- `integration/WebIntegrationTest` — full `RANDOM_PORT` round-trip via `RestClient`.

Both reuse `TestEventConfiguration`, `TestSecurityConfig`, and `RedisTestContainerConfig` from the backend test-jar.

## Run

This module is not standalone. It contributes to the runnable jar via [`app`](../app/README.md).
