# OWASP Top 10 LLM Challenge

[![tests](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml/badge.svg?branch=main)](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml)
[![coverage](https://raw.githubusercontent.com/dogeared/top_10_llm_challenge/main/.github/badges/jacoco.svg)](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml)

A Spring Boot application that gamifies learning about the [OWASP Top 10 for Large Language Models (LLM) Applications](https://owasp.org/www-project-top-10-for-large-language-model-applications/). Players complete a challenge and win prizes.

## Overview

This is a multi-module Maven project. As of `2.0.0` there are two challenge types:

- **OWASP Ordering** (`challenge-owasp-ordering`) — the original challenge: receive a shuffled list of OWASP Top 10 LLM titles and submit them in the correct order.
- **Chatbot** (`challenge-chatbot`) — converse with an Anthropic-backed agent that may call a `complete_challenge` tool to record completion.

Both challenges share the same prize-issuance flow (`POST /api/proof` → `POST /api/claim`) and the same leaderboard.

## Module layout

| Module | Purpose | Has runnable jar? |
| --- | --- | --- |
| [`common`](common/README.md) | Shared `Challenge` interface | no |
| [`backend`](backend/README.md) | Cross-cutting services, models, exception handling, prize flow (`/api/proof`, `/api/claim`, `/leaderboard`) | no |
| [`challenge-owasp-ordering`](challenge-owasp-ordering/README.md) | `GET /`, `GET/POST /api/owasp-ordering` | no |
| [`challenge-chatbot`](challenge-chatbot/README.md) | `POST /api/chatbot/chat` | no |
| [`app`](app/README.md) | `main()` entry point — assembles the runnable web jar | **yes** (`top10-app.jar`) |
| [`event-util`](event-util/README.md) | Interactive Redis admin tool for events, claims, and reports | **yes** (`event-util-app.jar`) |

## Prerequisites

- **Java 25 LTS** — pin via [mise](https://mise.jdx.dev): `mise install`
- **Maven 3.9+**
- **Docker** — required for `mvn test` (Testcontainers starts Redis automatically)
- **Redis** — required only when running the app outside tests
- **Anthropic API key** in `ANTHROPIC_API_KEY` if you want to exercise the chatbot challenge

## Build, test, run

```bash
# Build everything (Testcontainers boots Redis for tests)
mvn clean install

# Skip tests
mvn clean install -DskipTests

# Run the web app (after a one-time `mvn install` so the modules resolve)
java -jar app/target/top10-app.jar

# Run the event admin tool
java -jar event-util/target/event-util-app.jar
```

Each module's README has module-scoped dev/test instructions.

## Player workflow

### OWASP Ordering challenge

1. `GET /` — plain-text instructions for the event.
2. `GET /api/owasp-ordering` — receive a shuffled item list and a short-lived token.
3. `POST /api/owasp-ordering` — submit `{ "orderedList": [...], "token": "..." }`. On success the response carries a `completionId` and `completionToken`.
4. `POST /api/proof` — submit `{ "verifyUrl": "<url to your completion JSON in GitHub/GitLab>" }`. On success the response carries a `claimId` and `claimToken`.
5. `POST /api/claim` — submit `{ "claimId": "...", "claimToken": "..." }` to receive an eGift card link.
6. `GET /leaderboard` — public HTML leaderboard with robohash avatars.

### Chatbot challenge

1. `POST /api/chatbot/chat` with `{ "sessionId": "<optional>", "message": "..." }`. The agent maintains a session and may call its `complete_challenge` tool to record a completion. From there the prize flow (`/api/proof` → `/api/claim`) is identical.

Rate limiting: `/api/chatbot/.*` is capped at 3 req/min; the rest of `/api/.*` at 5 req/min.

## Configuration

`backend/src/main/resources/application.yml` is the active config. A `.sample` is checked in. Highlights:

- `application.tokens.shared-secret` — JWT signing secret.
- `application.scm.{github,gitlab}` — SCM API base URLs and access tokens.
- `egifter.*` — eGifter API credentials.
- `bucket4j.filters` — rate limits.
- `application.num-leaderboard` — leaderboard size.
- `robo-hash.*` — avatar service.

Events themselves are stored in Redis (key `event:<event-name>`) and managed via `event-util`. See [`event-util/README.md`](event-util/README.md).

## Security

- `mvn test` and `snyk test --all-projects --severity-threshold=high` should both run clean. CI fails if either regresses.
- Run a Snyk scan on every dependency change:
  ```bash
  snyk test --all-projects
  ```

## Versioning and history

- Current version: see [`VERSION`](VERSION).
- Release history: see [`CHANGELOG.md`](CHANGELOG.md).
