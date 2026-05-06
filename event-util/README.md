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
11. Exit
```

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
