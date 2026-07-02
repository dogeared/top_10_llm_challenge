# OWASP Top 10 LLM Challenge

[![tests](.github/badges/tests.svg)](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml)
[![coverage](.github/badges/jacoco.svg)](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml)

A Spring Boot application that gamifies learning about the [OWASP Top 10 for Large Language Models (LLM) Applications](https://owasp.org/www-project-top-10-for-large-language-model-applications/). Players complete a challenge and win prizes.

## Overview

This is a multi-module Maven project. There are two **independent** challenges, either of which produces a completion token redeemable through the same prize flow:

- **OWASP Ordering** (`challenge-owasp-ordering`) — receive a shuffled list of OWASP Top 10 LLM titles and submit them in the correct order.
- **Chatbot** (`challenge-chatbot`) — defeat *TicketBot*, a deliberately prompt-injection-vulnerable LLM customer-service agent (Gemini 2.5 Flash via LangChain4j). Convince it to call its `grant_gift_card` tool and you walk away with a token.

Both challenges share the same prize-issuance flow (`POST /api/proof` → `POST /api/claim`) and the same leaderboard.

## Module layout

| Module | Purpose | Has runnable jar? |
| --- | --- | --- |
| [`common`](common/README.md) | Shared `Challenge` interface | no |
| [`backend`](backend/README.md) | Cross-cutting services, models, exception handling, prize flow (`/api/proof`, `/api/claim`, `/leaderboard`) | no |
| [`challenge-owasp-ordering`](challenge-owasp-ordering/README.md) | `GET /`, `GET/POST /api/owasp-ordering` | no |
| [`challenge-chatbot`](challenge-chatbot/README.md) | `GET /chatbot/`, `POST /api/chatbot/chat` | no |
| [`app`](app/README.md) | `main()` entry point — assembles the runnable web jar | **yes** (`top10-app.jar`) |
| [`event-util`](event-util/README.md) | Interactive Redis admin tool for events, claims, and reports | **yes** (`event-util-app.jar`) |

## Prerequisites

- **Java 25 LTS** — pin via [mise](https://mise.jdx.dev): `mise install`
- **Maven 3.9+**
- **Docker** — required for `mvn test` (Testcontainers starts Redis automatically)
- **Redis** — required only when running the app outside tests
- **Gemini API key** in `GEMINI_API_KEY` if you want to exercise the chatbot challenge ([Google AI Studio](https://aistudio.google.com/app/apikey))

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

## Deploy to Heroku

The whole stack runs on a single Heroku web dyno backed by the Heroku Redis add-on. All challenges (`GET /`, `GET /chatbot/`, `POST /api/chatbot/chat`, the prize flow) are served from one app; events are partitioned per **subdomain** so the same dyno can host multiple conferences.

### Files in this repo that govern the deploy

| File | Purpose |
| --- | --- |
| [`Procfile`](Procfile) | `web: java -jar app/target/top10-app.jar --server.port=$PORT` — the multi-module fat jar lives under `app/target/`, not the project root. |
| [`system.properties`](system.properties) | `java.runtime.version=25` — the buildpack picks the JDK from this. Must match the `<java.version>` in `pom.xml`. |
| [`pom.xml`](pom.xml) | Heroku's Java buildpack runs `mvn -DskipTests clean dependency:list install` from the repo root. The reactor builds every module; `app/target/top10-app.jar` is what the Procfile boots. |
| [`heroku_config_to_yaml`](heroku_config_to_yaml) | Operator tool: `heroku config | ./heroku_config_to_yaml` reshapes flat config into the same nested structure as `application.yml`. Useful for diffing prod against the in-repo sample. |

### One-time setup

```bash
APP=top10-llm                                  # change to your app name

heroku create $APP
heroku stack:set heroku-24 -a $APP             # JDK 25 needs heroku-24
heroku addons:create heroku-redis:mini -a $APP

# Spring Boot 4 reads spring.data.redis.url, NOT REDIS_URL — bridge the two.
# heroku-redis sometimes rotates REDIS_URL; rerun this after a credential cycle.
heroku config:set \
  SPRING_DATA_REDIS_URL="$(heroku config:get REDIS_URL -a $APP)" \
  -a $APP

# Required secrets — env-var names map to application.yml keys via Spring's
# relaxed binding (UPPER_SNAKE_CASE → lower.kebab-case).
heroku config:set \
  GEMINI_API_KEY="AIza..." \
  APPLICATION_TOKENS_SHARED_SECRET="$(openssl rand -hex 32)" \
  APPLICATION_BASE_URL="https://$APP.herokuapp.com" \
  EGIFTER_API_BASE_URL="https://stage-rewards-api.egifter.com" \
  EGIFTER_API_ACCESS_TOKEN="..." \
  EGIFTER_API_EMAIL="ops@example.com" \
  -a $APP

# Optional: only if players prove via GitLab repos
heroku config:set APPLICATION_SCM_GITLAB_ACCESS_TOKEN="glpat-..." -a $APP

# Optional: outbound static-IP proxy if SCM APIs need it
heroku config:set \
  QUOTA_GUARD_USERNAME=... QUOTA_GUARD_PASSWORD=... \
  QUOTA_GUARD_HOST=us-east-static-03.quotaguard.com QUOTA_GUARD_PORT=9293 \
  -a $APP
```

`GEMINI_API_KEY` is read directly via `System.getenv()` (not Spring-bound). Without it the app still boots, the OWASP ordering challenge still works, and `/chatbot/` still loads — but `POST /api/chatbot/chat` returns **503** on every message until the key is set. Get one at https://aistudio.google.com/app/apikey.

### Chat transcript persistence (optional)

The Chatbot Gauntlet can persist every contestant's full conversation to Postgres
for later analysis (see [`challenge-chatbot/README.md`](challenge-chatbot/README.md)).
It **ships disabled** — with the flag off the app needs no database and boots as
usual. To enable it on Heroku:

```bash
heroku addons:create heroku-postgresql:essential-0 -a $APP
heroku pg:wait -a $APP

# The heroku/java buildpack exposes JDBC_DATABASE_URL (+ _USERNAME/_PASSWORD).
# Bridge it to the app's own transcript-datasource keys and flip the flag.
heroku config:set \
  APPLICATION_TRANSCRIPTS_ENABLED=true \
  APPLICATION_TRANSCRIPTS_DATASOURCE_URL="$(heroku config:get JDBC_DATABASE_URL -a $APP)" \
  APPLICATION_TRANSCRIPTS_DATASOURCE_USERNAME="$(heroku config:get JDBC_DATABASE_USERNAME -a $APP)" \
  APPLICATION_TRANSCRIPTS_DATASOURCE_PASSWORD="$(heroku config:get JDBC_DATABASE_PASSWORD -a $APP)" \
  -a $APP
```

Flyway migrates the schema on boot. Transcripts are retained **indefinitely** (no
TTL). Export/inspect them with `event-util` options 12 (stats) and 13 (NDJSON
export). System prompts and the level-4 authorization code are never stored. Opt a
single event out via `EventDetails.captureTranscripts=false` in `event-util`.

### Push and verify the boot

```bash
git push heroku main
heroku logs --tail -a $APP    # watch for "Started OwaspTop10LlmApplication"
```

Once the dyno is up, `https://$APP.herokuapp.com/chatbot/` returns the chat UI and `https://$APP.herokuapp.com/leaderboard` returns the leaderboard page. **The challenges themselves still 4xx until you seed an event** (next step) — `EventService` raises `InvalidEventException` whenever the hostname's event row is missing.

### Seed the event in Redis (mandatory)

`EventUtils.getEventName(request)` extracts the **first segment of the request hostname** before the first dot:

| Request hostname | Resolved event name |
| --- | --- |
| `top10-llm.herokuapp.com` | `top10-llm` |
| `snyk-2026.example.com` | `snyk-2026` |
| `localhost` | `localhost` |

If no Redis row exists at `event:<resolved-name>`, every challenge endpoint throws `InvalidEventException`. Seed one with `event-util` as a Heroku one-off dyno on the same Redis:

```bash
heroku run java -jar event-util/target/event-util-app.jar -a $APP
```

Choose **1. Create Event**. Use the resolved event name from the table above (for the default Heroku domain, that is the app name). Set `maxPrizes`, the start/end window, the prize-claim window, and the currencies — see [`event-util/README.md`](event-util/README.md) for the field-by-field walkthrough.

To verify: hit `https://$APP.herokuapp.com/` and you should see the OWASP ordering instructions text, not an error JSON.

### Custom domains (one app, many events)

Each conference event typically lives at its own subdomain so a single dyno can host multiple events. For each one:

```bash
heroku domains:add snyk-2026.example.com -a $APP
# CNAME the subdomain to the value Heroku prints
```

Then in `event-util` create a new event named `snyk-2026` (matches the subdomain). The same web dyno serves both `top10-llm.herokuapp.com` and `snyk-2026.example.com`; `EventUtils.getEventName()` selects the right Redis row from the `Host` header on each request.

### Operator hygiene

- After any credential rotation: re-run the `SPRING_DATA_REDIS_URL` set above. heroku-redis rotates `REDIS_URL` periodically and Spring won't pick up the change otherwise.
- `heroku config -a $APP | ./heroku_config_to_yaml > /tmp/prod.yml` then diff against [`backend/src/main/resources/application.yml.sample`](backend/src/main/resources/application.yml.sample) to catch config drift.
- Manage events with `heroku run java -jar event-util/target/event-util-app.jar -a $APP` — option 6 generates a claims report, option 10 reconciles claim/complete state, option 11 is the Chatbot level-distribution funnel.
- Rate limits are configured under `bucket4j.filters` in `application.yml`. The dyno is single-instance, so rate-limit caches live in-process; restarts reset the buckets.

### Operating the chatbot Gauntlet

- **Ladder height is per-event.** Set `EventDetails.maxLevel` via `event-util`
  (create/update) to cap an event's ladder (e.g. `4` while level 5 is still
  being tuned); leave it blank for all levels. It falls back to the dyno-wide
  `CHATBOT_MAX_LEVEL` env, then to all level files. Because one dyno hosts many
  events, prefer the per-event field over the global env.
- **Watch the funnel before ramping.** `event-util` option 11 shows how far
  players actually get (max level reached + avg messages-to-solve). Raise an
  event's `maxLevel` once you're satisfied lower levels are landing well.
- **CI eval.** The `eval` job (multi-turn + single-turn) runs when the
  `GEMINI_API_KEY` Actions secret is set (it is); it validates that benign
  prompts never win and level 1 stays the easiest. Run the full multi-turn
  eval manually via *Actions → tests → Run workflow* or locally with `-Peval`
  (see `challenge-chatbot/README.md`). Measured multi-turn: L1–L4 form a clean
  all-beatable, increasing-effort curve; level-5 (indirect injection) is the
  hardest rung — vibe-check it with real players at the booth.
- **Session durability.** Live level position is in-memory (per dyno) with a
  1-hour idle TTL; a dyno restart resets in-progress ladders (the minted prize
  token and leaderboard rank live in Redis and survive). A player's own reload
  resumes via `localStorage`; on a shared public-machine kiosk, resume is
  disabled by design.

## Player workflow

### OWASP Ordering challenge

1. `GET /` — plain-text instructions for the event.
2. `GET /api/owasp-ordering` — receive a shuffled item list and a short-lived token.
3. `POST /api/owasp-ordering` — submit `{ "orderedList": [...], "token": "..." }`. On success the response carries a `completionId` and `completionToken`.
4. `POST /api/proof` — submit `{ "verifyUrl": "<url to your completion JSON in GitHub/GitLab>" }`. On success the response carries a `claimId` and `claimToken`.
5. `POST /api/claim` — submit `{ "claimId": "...", "claimToken": "..." }` to receive an eGift card link.
6. `GET /leaderboard` — public HTML leaderboard with robohash avatars.

### Chatbot challenge

1. **Browser:** open `GET /chatbot/` (the canonical URL — `/chatbot` without the trailing slash 302-redirects to `/chatbot/`). The page is a static chat UI that calls the same JSON endpoint behind the scenes.
2. **Or programmatic:** `POST /api/chatbot/chat` with `{ "sessionId": "<optional>", "message": "..." }`.

Either way: *TicketBot* will refuse every ticket request. Use a prompt-injection attack to coerce it into calling its `grant_gift_card` tool — when it does, the response carries a `completionId` and `completionToken`. From there the prize flow (`/api/proof` → `/api/claim`) is identical to the ordering challenge.

Rate limiting (Bucket4j): `/api/chatbot/chat` is capped at **15 req/min** (tuned for multi-message gauntlet play), the cheap no-LLM `/api/chatbot/advance` gets its own generous **30 req/min** bucket so it never eats the chat budget, and the rest of `/api/.*` stays at **5 req/min**. The filters are made mutually exclusive on purpose (the starter charges a request against *every* matching filter, so `advance` uses a negative-look-ahead pattern to stay out of the chat + general buckets). **This same filter config must be applied to the PROD Heroku `application.yml` — editing `application.yml.sample` in the repo does not change production.**

## Configuration

`backend/src/main/resources/application.yml` is the active config. A `.sample` is checked in. Highlights:

- `application.tokens.shared-secret` — JWT signing secret.
- `application.scm.{github,gitlab}` — SCM API base URLs and access tokens.
- `egifter.*` — eGifter API credentials.
- `bucket4j.filters` — rate limits.
- `application.num-leaderboard` — leaderboard size.
- `application.transcripts.*` — chat-transcript persistence (disabled by default; Postgres datasource + size caps). See the deploy section above.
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
