# event-util

Interactive command-line tool for managing events and claims directly in Redis. Packaged as its own fat jar so it can be operated independently of the running application.

## What it does

`EventUtil` is a `CommandLineRunner` Spring Boot app. Connect it to the same Redis instance the web app uses, and it offers a numeric menu:

```
=== EventUtil Menu ===
1. Create Event
2. Read Event
3. Update Event
4. Delete Event
5. List All Events
6. Generate Claims Report
7. List Claims Details
8. Update Claim Token Expiration
9. Show Alias from Claim ID
10. Claim/Complete Diff Report
11. Chatbot Level Distribution Report
12. Transcript Stats
13. Export Transcripts (NDJSON)
14. Exit
```

Options **12** and **13** operate on the Postgres-backed chat transcripts and are
only useful when transcript capture is enabled (`application.transcripts.enabled=true`
plus a datasource url); otherwise they report that capture is disabled. Option 12
prints per-event session counts, outcome distribution, and average messages per
session; option 13 dumps an event's full transcripts as NDJSON (one session per
line) to a file or stdout for offline analysis.

Create/Update Event prompt for a **prize-claim window per currency** (4.5.0+ — the window is a
property of the currency, not the event). The prompt is pre-filled with the event's start/end dates,
so pressing Enter accepts the usual case of one shared window; a currency left without a window
rejects every claim in it. See the [main README](../README.md#per-currency-prize-claim-windows).

Use it to seed test events, inspect/update production events, or reconcile claim state.

## Build

```bash
mvn -pl event-util -am install
```

Output: `event-util/target/event-util-app.jar`.

## Run

```bash
# Point at the same Redis the app uses
docker run -d --name redis -p 6379:6379 redis:7-alpine

java -jar event-util/target/event-util-app.jar
```

The tool reads the same `application.yml` configuration as the web app (Redis host, JWT secret, etc.). Override Redis with `--spring.data.redis.host=...` / `--spring.data.redis.port=...` as needed.

## Test

This module has no automated tests — it is operator tooling that mutates Redis interactively. Validate changes against a non-production Redis before pointing it at prod.
