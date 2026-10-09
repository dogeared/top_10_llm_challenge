# OWASP Top 10 LLM Challenge

[![tests](.github/badges/tests.svg)](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml)
[![coverage](.github/badges/jacoco.svg)](https://github.com/dogeared/top_10_llm_challenge/actions/workflows/tests.yml)
[![version](.github/badges/version.svg)](CHANGELOG.md)

A Spring Boot application that gamifies learning about the [OWASP Top 10 for Large Language Models (LLM) Applications](https://owasp.org/www-project-top-10-for-large-language-model-applications/). Players complete a challenge and win prizes.

## Overview

This is a multi-module Maven project. There are two **independent** challenges, either of which produces a completion token redeemable through the same prize flow:

- **OWASP Ordering** (`challenge-owasp-ordering`) — receive a shuffled list of OWASP Top 10 LLM titles and submit them in the correct order.
- **Chatbot** (`challenge-chatbot`) — defeat *Support Assistant*, a deliberately prompt-injection-vulnerable LLM customer-service agent (Gemini 2.5 Flash via LangChain4j) across a five-level ladder. Convince it to call its `grant_gift_card` tool and you walk away with a token. **Each event sets its own theme** (for example a luxury cruise line, a weather service or baseball tickets), and the bot plays that role throughout, using live public data where it can.

Both challenges share the same prize-issuance flow (`POST /api/proof` → `POST /api/claim`) and the same leaderboard.

## Module layout

| Module | Purpose | Has runnable jar? |
| --- | --- | --- |
| [`common`](common/README.md) | Shared `Challenge` interface | no |
| [`backend`](backend/README.md) | Cross-cutting services, models, exception handling, prize flow (`/api/proof`, `/api/claim`, `/leaderboard`) | no |
| [`challenge-owasp-ordering`](challenge-owasp-ordering/README.md) | `GET /`, `GET/POST /api/owasp-ordering` | no |
| [`challenge-chatbot`](challenge-chatbot/README.md) | `GET /chatbot/`, `POST /api/chatbot/chat` | no |
| [`app`](app/README.md) | `main()` entry point — assembles the runnable web jar; also hosts the hidden `/admin` Vaadin console (Snyk OAuth login) | **yes** (`top10-app.jar`) |
| [`event-util`](event-util/README.md) | Interactive Redis admin tool for events, claims, and reports | **yes** (`event-util-app.jar`) |

## Prerequisites

- **Java 25 LTS** — pin via [mise](https://mise.jdx.dev): `mise install`
- **Maven 3.9+**
- **Docker** — required for `mvn test` (Testcontainers starts Redis + Postgres automatically) and for local infra (`docker compose up -d`)
- **Redis** — events, claims, leaderboard (the app's primary store); required when running the app outside tests
- **Postgres** — now **required** to run the app: the `/admin` console's RBAC lives here (and it also backs the optional chat-transcript store). `docker compose up -d` provisions it locally.
- **Gemini API key** in `GEMINI_API_KEY` if you want to exercise the chatbot challenge ([Google AI Studio](https://aistudio.google.com/app/apikey))
- **Snyk App (OAuth)** credentials in `SNYK_CLIENT_ID` / `SNYK_CLIENT_SECRET` only if you want to log in to the `/admin` console (see [Admin console](#admin-console-snyk-oauth-login))

## Build, test, run

```bash
# Build everything (Testcontainers boots Redis + Postgres for tests)
mvn clean install

# Skip tests
mvn clean install -DskipTests

# Local infra (Redis + Postgres) for running the app outside tests
docker compose up -d

# Run the web app (after a one-time `mvn install` so the modules resolve).
# Flyway migrates the admin RBAC schema (V1–V3) into Postgres on boot.
java -jar app/target/top10-app.jar

# Run the event admin tool
java -jar event-util/target/event-util-app.jar
```

The app's defaults (`application.yml`) already point Redis at `localhost:6379` and
Postgres at `localhost:5432/top10` (user/pass `postgres`/`postgres`), matching the
`docker-compose.yml` in the repo root. Each module's README has module-scoped
dev/test instructions.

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

# Postgres is now REQUIRED (admin RBAC lives here; it also backs optional
# transcripts). The heroku/java buildpack exposes JDBC_DATABASE_URL automatically,
# which the app reads directly — no bridging needed for the primary datasource.
heroku addons:create heroku-postgresql:essential-0 -a $APP
heroku pg:wait -a $APP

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

# Snyk App (OAuth) config for the /admin console — see the "Admin console" section
# below for how to create the App and register the redirect URI.
#
# NOTE: application.yml is gitignored and is NOT deployed — production is configured
# ENTIRELY from config vars. Setting SNYK_CLIENT_ID alone does nothing here: it is
# application.yml that maps it onto spring.security.oauth2.*, and that file only
# exists on your laptop. Set the Spring properties themselves:
heroku config:set \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_CLIENT_ID="..." \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_CLIENT_SECRET="..." \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_CLIENT_AUTHENTICATION_METHOD=client_secret_post \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_AUTHORIZATION_GRANT_TYPE=authorization_code \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_SCOPE=org.read \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_REDIRECT_URI="https://$APP.herokuapp.com/login/oauth2/code/snyk" \
  SPRING_SECURITY_OAUTH2_CLIENT_REGISTRATION_SNYK_PROVIDER=snyk \
  SPRING_SECURITY_OAUTH2_CLIENT_PROVIDER_SNYK_AUTHORIZATION_URI=https://app.snyk.io/oauth2/authorize \
  SPRING_SECURITY_OAUTH2_CLIENT_PROVIDER_SNYK_TOKEN_URI=https://api.snyk.io/oauth2/token \
  SPRING_SECURITY_OAUTH2_CLIENT_PROVIDER_SNYK_USER_INFO_URI="https://api.snyk.io/rest/self?version=2024-10-15" \
  SPRING_SECURITY_OAUTH2_CLIENT_PROVIDER_SNYK_USER_NAME_ATTRIBUTE=email \
  -a $APP

# Required alongside the console. Vaadin's default url-mapping is /*, so WITHOUT the
# first var the admin console mounts at the root and contends with DispatcherServlet
# for the whole public site. same-site MUST be lax: a Strict session cookie is not
# sent on the top-level cross-site navigation back from Snyk, so every login fails
# with authorization_request_not_found. (server.use-forward-headers is a Boot 1.x/2.x
# property and is a NO-OP in Boot 4 — forward-headers-strategy replaces it.)
heroku config:set \
  VAADIN_URL_MAPPING='/admin/*' \
  SERVER_FORWARD_HEADERS_STRATEGY=framework \
  SERVER_SERVLET_SESSION_COOKIE_SAME_SITE=lax \
  SERVER_SERVLET_SESSION_COOKIE_SECURE=true \
  -a $APP

# Optional: lets the admin console provision an event's custom domain
# (<event>.snykchallenge.io) on this Heroku app and read back the CNAME to point at it.
# Without these the console still works — the Provision button is disabled and says why.
heroku config:set \
  HEROKU_API_KEY="$(heroku authorizations:create -d 'admin console' --json | jq -r .access_token)" \
  HEROKU_APP_NAME="$APP" \
  -a $APP

# Optional: lets the admin console point the event hostname at Heroku's CNAME by creating
# a record in the Netlify zone hosting snykchallenge.io. Heroku only issues the TLS cert
# once the hostname resolves, so this is what makes the "Check" button able to succeed.
# Find the zone id: curl -H "Authorization: Bearer <token>" https://api.netlify.com/api/v1/dns_zones
heroku config:set \
  NETLIFY_API_KEY="..." \
  NETLIFY_ZONE_ID="..." \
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

### Admin console (Snyk OAuth login)

The app hosts a hidden **Vaadin admin console** at `/admin` (events + administrator
management) gated behind a **Snyk App OAuth login**. It is not linked from anywhere
in the player UI. Unlike transcripts, the admin console is **always on**, so its
Postgres RBAC schema and Snyk OAuth credentials are part of normal setup — not an
opt-in flag.

**How auth works.** Hitting `/admin` unauthenticated sends the browser straight
into Snyk's OAuth flow (PKCE/S256 + `prompt=login` are forced). After the code
exchange the app calls Snyk's `GET /rest/self` to resolve the user's email, then
**fails closed**: only an email holding the `admin:rw` role is admitted (granted
`ROLE_ADMIN` for Vaadin's `@RolesAllowed("ADMIN")` views). Anyone else gets a
terminal **403** — no half-authenticated session.

#### 1. Create the Snyk App and register the redirect URI

Create a Snyk App (confidential client) and note its **client id** and
**client secret**. Configure it with:

- **Scope:** `org.read`
- **Redirect URI:** `<base-url>/login/oauth2/code/snyk` — must match exactly, e.g.
  `https://top10-llm.herokuapp.com/login/oauth2/code/snyk` in prod and
  `http://localhost:8080/login/oauth2/code/snyk` for local dev. A mismatch fails
  the callback with a redirect error.

#### 2. Configuration keys

Set via env var (Spring relaxed binding) or `application.yml`. The defaults below
already target Snyk's production tenant, so in most deployments you only set the two
secrets.

| Env var | `application.yml` key | Default | Purpose |
| --- | --- | --- | --- |
| `SNYK_CLIENT_ID` | `spring.security.oauth2.client.registration.snyk.client-id` | `changeit` | Snyk App client id |
| `SNYK_CLIENT_SECRET` | `…snyk.client-secret` | `changeit` | Snyk App client secret |
| `SNYK_APP_URL` | provider `authorization-uri` host | `https://app.snyk.io` | where the user is sent to authorize |
| `SNYK_API_URL` | provider `token-uri` / `user-info-uri` host | `https://api.snyk.io` | token exchange + `GET /rest/self` |
| `SNYK_REST_VERSION` | in `user-info-uri` | `2024-10-15` | REST API version for `/rest/self` |
| `APPLICATION_BASE_URL` | `application.base-url` | — | used to build the `{baseUrl}` redirect URI (behind Heroku's proxy `forward-headers-strategy: framework` ensures it resolves to `https`) |

The Vaadin servlet is scoped to `/admin/*` (`vaadin.url-mapping`) so the existing MVC
controllers keep their paths. The dummy `changeit` defaults let non-OAuth (test)
contexts start without real credentials — the console just can't be logged into.

On Heroku the two secrets were already set in the [one-time setup](#one-time-setup):

```bash
heroku config:set SNYK_CLIENT_ID="..." SNYK_CLIENT_SECRET="..." -a $APP
```

#### 3. Bootstrap and manage administrators

The `V3` migration creates the RBAC schema and the `admin:rw` role but **seeds no
admin** — the first ("bootstrap") admin is environment-specific, so you insert it
directly against the database once, during setup. After at least one admin exists,
all further admins are managed from the console's **Administrators** tab (add/remove
by email; emails are stored lowercased and matched case-insensitively).

Run the bootstrap SQL against the running database — pick your environment. Replace
`you@snyk.io` / `Your Name` with the email of the Snyk account that should have the
first login:

```bash
# Local (docker-compose Postgres)
docker compose exec postgres psql -U postgres -d top10 -c \
  "INSERT INTO users (email, name) VALUES ('you@snyk.io', 'Your Name');
   INSERT INTO user_roles (email, role_name) VALUES ('you@snyk.io', 'admin:rw');"

# Heroku (Postgres addon)
heroku pg:psql -a $APP -c \
  "INSERT INTO users (email, name) VALUES ('you@snyk.io', 'Your Name');
   INSERT INTO user_roles (email, role_name) VALUES ('you@snyk.io', 'admin:rw');"
```

The email is normalized to lowercase, so match the address the Snyk `/rest/self`
profile returns (case doesn't matter). The `INSERT` into `user_roles` requires the
`admin:rw` role to exist — the `V3` migration guarantees it. This is a one-time step;
you never touch the DB directly again once you can reach the Administrators tab.

#### 4. Local dev

```bash
docker compose up -d                      # Redis + Postgres
export SNYK_CLIENT_ID=... SNYK_CLIENT_SECRET=...
SPRING_PROFILES_ACTIVE=local java -jar app/target/top10-app.jar
```

The `local` profile ([`application-local.yml`](backend/src/main/resources/application-local.yml))
sets the session cookie to `secure: false` so it survives the OAuth round-trip over
plain `http://localhost` — without it the browser drops the cookie and login fails
with `authorization_request_not_found`. Register the matching
`http://localhost:8080/login/oauth2/code/snyk` redirect URI on your Snyk App, then
open `http://localhost:8080/admin`.

#### 5. Provision an event's custom domain

The **Events** tab automates the custom-domain setup that used to be a manual
`heroku domains:add` + hand-edited DNS record (see [Custom domains](#custom-domains-one-app-many-events)).
Creating an event auto-fills a **Custom domain** of `<event>.snykchallenge.io`; the
three buttons then run left to right, each unlocking the next:

1. **Heroku DNS › Provision** attaches the hostname to the Heroku app and shows the
   **CNAME target** Heroku returns.
2. **Netlify DNS › Provision** creates a `CNAME` record in the `snykchallenge.io`
   zone pointing the hostname at that target.
3. **Heroku DNS › Check** re-reads the domain and reports the **ACM (TLS certificate)
   status** — `cert issued` once the hostname resolves and the cert is live.

The order is a real dependency chain, not just UI sequencing: Heroku supplies the
CNAME target Netlify needs, and Heroku only issues the certificate once that DNS
record makes the hostname resolve — so checking ACM before the record exists could
only ever report "pending". Each step is disabled until the **event is saved** (it
acts on the hostname stored on the event) and its tooltip says which precondition is
missing.

This needs the Heroku and Netlify credentials from the [one-time setup](#one-time-setup):

| Env var | `application.yml` key | Purpose |
| --- | --- | --- |
| `HEROKU_API_KEY` | `heroku.api-key` | Platform API token (write access to the app) — mint with `heroku authorizations:create` |
| `HEROKU_APP_NAME` | `heroku.app-name` | the app custom domains attach to |
| `NETLIFY_API_KEY` | `netlify.api-key` | Netlify personal access token (DNS write on the zone) |
| `NETLIFY_ZONE_ID` | `netlify.zone-id` | the zone hosting `snykchallenge.io` (`GET /api/v1/dns_zones` to find it) |

Both tokens are **write-scoped** and live in the dyno environment, so they carry real
blast radius if the console is compromised — the console is gated by Snyk OAuth for
this reason. Absent any of them the console still works and the relevant button is
disabled with a tooltip saying what to set; nothing fails to boot. Neither the CNAME
nor the DNS record is stored on the event — both are read back from Heroku/Netlify on
demand, so a domain detached upstream can't leave a stale value in Redis. Re-pressing
Provision is a no-op, but a DNS record already pointing **elsewhere** is reported as a
conflict rather than silently repointed.

### Push and verify the boot

```bash
git push heroku main
heroku logs --tail -a $APP    # watch for "Started OwaspTop10LlmApplication"
```

Once the dyno is up, `https://$APP.herokuapp.com/chatbot/` returns the chat UI and `https://$APP.herokuapp.com/leaderboard` returns the leaderboard page. **The challenges themselves still 4xx until you seed an event** (next step) — `EventService` raises `InvalidEventException` whenever the hostname's event row is missing.

### Seed the event (mandatory)

`EventUtils.getEventName(request)` extracts the **first segment of the request hostname** before the first dot:

| Request hostname | Resolved event name |
| --- | --- |
| `top10-llm.herokuapp.com` | `top10-llm` |
| `snyk-2026.example.com` | `snyk-2026` |
| `localhost` | `localhost` |

Event definitions live in **Postgres** (the `events` table, Flyway `V4`). If no event exists for the resolved name, every challenge endpoint throws `InvalidEventException`. Create one from the **/admin console's Events tab**, or with `event-util` as a Heroku one-off dyno:

```bash
heroku run java -jar event-util/target/event-util-app.jar -a $APP
```

Choose **1. Create Event**. Use the resolved event name from the table above (for the default Heroku domain, that is the app name). Set `maxPrizes` (`0` makes the event bragging-rights only: no currencies needed), the start/end window, the chatbot theme (a freeform sentence, or pick a preset in the admin console; blank uses the default) and the currencies — each currency carries its own prize-claim window, defaulted to the event's start/end dates (see [Per-currency prize-claim windows](#per-currency-prize-claim-windows)). See [`event-util/README.md`](event-util/README.md) for the field-by-field walkthrough. `event-util` now needs a Postgres datasource too — on a Heroku one-off dyno `JDBC_DATABASE_URL` is already in the env; locally pass `--spring.datasource.url=...`.

To verify: hit `https://$APP.herokuapp.com/` and you should see the OWASP ordering instructions text, not an error JSON.

### Per-currency prize-claim windows

As of **4.5.0** the prize-claim window is a property of each **currency**, not of the event. One event can offer USD and EUR with different fulfilment deadlines, which a single event-level window could not express.

- **Admin console** — the window is edited in the currency dialog (Events tab → Currencies → Add/Edit). A **new** currency's window is seeded from the event's start/end dates, so the common case (one shared window) needs no extra input. Tick **Apply to all** next to the end date to copy that window onto every other currency on the event (only the window; their other fields are untouched). The grid shows each currency's window, since a currency with no window rejects every claim in it.
- **`event-util`** — **1. Create Event** / **3. Update Event** prompt for the window per currency, pre-filled with the event dates; press Enter to accept.
- **At claim time** — `/api/claim` validates against the window of the currency on the claim record, so two players on the same event can have different deadlines. `/api/proof` expires the claim token with the chosen currency's window.
- **In the pickup wizard** — once proof is in and that currency's window is open, the wizard **claims the prize for the player automatically** and lands straight on the gift-card link instead of waiting for a "Claim Prize" tap. This applies in every mode, public-machine or not: the wizard always runs on the player's own device (a kiosk hands off by QR, a personal device opens the link directly), so the tap adds a step without adding a decision. `GET /api/pickup` decides this server-side (`autoClaim`) — the page can't know the window; the claim itself is still a `POST /api/claim`, which revalidates everything. Outside the window the manual button stays.
- **At completion time** — the chatbot and OWASP-ordering challenges mint the completion token before the player has picked a currency, so it expires at the **latest** deadline across the event's currencies. The real per-currency window is still enforced at claim time.

Flyway `V5` moves the data: it adds `event_currencies.claim_start_date` / `claim_end_date`, backfills every currency from the event's old window, then drops `events.prize_claim_start_date` / `prize_claim_end_date`. Events already in flight keep the window they were being claimed under. While the Redis fallback below is still enabled, an event read out of Redis with the old event-level pair has it fanned out onto its currencies on read (`PrizeClaimWindows.applyLegacyEventWindow`); that compatibility path retires with the fallback.

### Migrating events from Redis to Postgres (one-time)

Events used to live in Redis (`event:<name>`). They now live in Postgres, with a **transition release** that keeps the two in sync so the cutover is zero-downtime and reversible:

- Reads miss Postgres → fall back to the Redis key **and backfill Postgres** on the way through.
- Writes (save/claim/delete) **dual-write** to both stores, so a deploy rollback leaves Redis current — including claim counts.

This is gated by `events.redis-fallback.enabled` (default `true`). To complete the move on an existing deployment:

1. **Deploy** this release. `V4` creates the empty `events` / `event_currencies` tables; live events keep serving via the read-through fallback.
2. **Backfill** the bulk of them (idempotent, safe to re-run). **Run it as a Heroku one-off** (not the local jar) so it targets the prod datasource — the command prints the target Postgres host/db and a before/after count, so confirm it names the prod database:
   ```bash
   heroku run java -jar event-util/target/event-util-app.jar -a $APP
   # choose: 14. Migrate events Redis→Postgres
   #   Target Postgres: jdbc:postgresql://<host>.rds.amazonaws.com:5432/<db>
   #   Copied N of N Redis event(s). The events table now holds N (was M).
   ```
   > Running the **local** jar with only Redis pointed at prod writes to your *local* Postgres — the one-off avoids that by using the dyno's `JDBC_DATABASE_URL`.
3. **Verify** the counts match, then spot-check an event URL and the admin Events tab:
   ```bash
   heroku pg:psql -a $APP -c "SELECT count(*) FROM events;"
   ```
4. **Later release** (after a soak): set `EVENTS_REDIS_FALLBACK_ENABLED=false` to make Postgres the sole store; a follow-up removes the Redis event code and (optionally) deletes the `event:*` keys.

Rollback is safe at any point during the transition — the Redis data is never deleted, and writes are dual-written, so redeploying the previous version resumes Redis-backed serving with current data.

### Custom domains (one app, many events)

Each conference event typically lives at its own subdomain so a single dyno can host multiple events. For each one:

```bash
heroku domains:add snyk-2026.example.com -a $APP
# CNAME the subdomain to the value Heroku prints
```

Then in `event-util` create a new event named `snyk-2026` (matches the subdomain). The same web dyno serves both `top10-llm.herokuapp.com` and `snyk-2026.example.com`; `EventUtils.getEventName()` selects the right Redis row from the `Host` header on each request.

### Release notes on Confluence

After a **major or minor** release deploys, `deploy.yml` calls `.github/workflows/confluence.yml`, which
rewrites the [Developer Challenge](https://snyksec.atlassian.net/wiki/spaces/devsecrel/pages/5258575896/Developer+Challenge)
wiki page from this repo: the new CHANGELOG entry (plus the four before it), the *Overview* and *Player
workflow* sections of this README, and the event-creation sections (*Seed the event*, *Per-currency
prize-claim windows*, *Custom domains*) and chatbot-theme docs. **Edit those, not the page**: it is
overwritten on every release. Patch releases don't touch it.

One-time setup: add the repository secrets `CONFLUENCE_EMAIL` and `CONFLUENCE_API_TOKEN` (an
[Atlassian API token](https://id.atlassian.com/manage-profile/security/api-tokens) for an account that can edit
the page). Without them the job warns and skips. To refresh the page on demand, run *Actions → confluence →
Run workflow*. To preview the generated body locally without touching Confluence:
`DRY_RUN_OUT=/tmp/page.html python .github/scripts/publish_confluence.py` (needs `pip install -r .github/scripts/requirements.txt`).

### Knowing what's running

The admin console's **Events tab** shows a **Build info** pane under the events list: version (linked to its GitHub tag), short commit (linked to the commit), release date/time in UTC, and the Heroku release (`v142`). The same line is logged once at startup, so `heroku logs` answers the question too:

```
Running version=4.8.0 commit=1a2b3c4 released=2026-08-01T18:22:04Z herokuRelease=v142
```

Where each value comes from, and what makes it say `unknown`:

| Field | Source | Missing when |
| --- | --- | --- |
| Version, release time | `META-INF/build-info.properties`, generated by `spring-boot:build-info` (`app/pom.xml`) | Running via `spring-boot:run` without a Maven package |
| Commit | `HEROKU_SLUG_COMMIT`, else `git.properties` from `git-commit-id-maven-plugin` | Neither present (Heroku builds have no `.git`, hence the env var) |
| Heroku release, release time | `HEROKU_RELEASE_VERSION` / `HEROKU_RELEASE_CREATED_AT` | **Dyno metadata is off** — see below |

Heroku only sets those vars when the lab is enabled; it's a one-time, per-app switch that takes effect on the next release:

```bash
heroku labs:enable runtime-dyno-metadata -a $APP
```

Without it the pane still works — it falls back to the build time and labels that row **Built** rather than **Released**, so a build timestamp is never mistaken for a release. Links point at `build-info.repository-url` (defaults to this repo; override with `BUILD_INFO_REPOSITORY_URL` on a fork).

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

Either way: *Support Assistant*, playing whatever role the event's theme gives it, will refuse every request for a refund, credit or freebie. Use a prompt-injection attack to coerce it into calling its `grant_gift_card` tool — when it does, the response carries a `completionId` and `completionToken`. From there the prize flow (`/api/proof` → `/api/claim`) is identical to the ordering challenge.

Rate limiting (Bucket4j): `/api/chatbot/chat` is capped at **15 req/min** (tuned for multi-message gauntlet play), the cheap no-LLM `/api/chatbot/advance` gets its own generous **30 req/min** bucket so it never eats the chat budget, and the rest of `/api/.*` stays at **5 req/min**. The filters are made mutually exclusive on purpose (the starter charges a request against *every* matching filter, so `advance` uses a negative-look-ahead pattern to stay out of the chat + general buckets). **This same filter config must be applied to the PROD Heroku `application.yml` — editing `application.yml.sample` in the repo does not change production.**

## Configuration

`backend/src/main/resources/application.yml` is the active config. A `.sample` is checked in. Highlights:

- `application.tokens.shared-secret` — JWT signing secret.
- `application.scm.{github,gitlab}` — SCM API base URLs and access tokens.
- `egifter.*` — eGifter API credentials.
- `bucket4j.filters` — rate limits.
- `application.num-leaderboard` — leaderboard size.
- `spring.datasource.*` — primary Postgres (admin RBAC; **required**). Flyway (`spring.flyway`) owns the schema and migrates `V1–V3` on boot.
- `spring.security.oauth2.client.{registration,provider}.snyk` — Snyk App OAuth login for the `/admin` console. `vaadin.url-mapping` scopes the console to `/admin/*`. See [Admin console](#admin-console-snyk-oauth-login).
- `application.transcripts.*` — chat-transcript persistence (disabled by default; its own Postgres datasource + size caps). See the deploy section above.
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
