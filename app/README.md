# app

Runnable web application. Aggregates `backend`, `challenge-owasp-ordering`, and `challenge-chatbot` into a single fat jar.

## What it does

- Provides `OwaspTop10LlmApplication.main()` (the Spring Boot entry point).
- Annotated `@SpringBootApplication @EnableCaching @EnableScheduling`.
- Component-scans `dev.dogeared.*` so every controller, service, and challenge bean is picked up.

## Build

```bash
mvn -pl app -am install
```

Output: `app/target/top10-app.jar` (Spring Boot fat jar).

## Run

```bash
# Redis must be running
docker run -d --name redis -p 6379:6379 redis:7-alpine

# Gemini key required for the chatbot challenge (https://aistudio.google.com/app/apikey)
export GEMINI_API_KEY=AIza...

java -jar app/target/top10-app.jar
```

By default the app binds to port `8080` and reads config from `backend/src/main/resources/application.yml` (bundled into the jar). Override with `--server.port=...` or any standard Spring property.

### Dev loop with `mvn spring-boot:run`

```bash
mvn -pl app spring-boot:run
```

## Test

```bash
mvn -pl app test
```

There are no app-level tests today — the module is glue. Functional coverage lives in `backend` and `challenge-*`.

## Endpoints exposed

| Method | Path | Source module |
| --- | --- | --- |
| GET | `/` | `challenge-owasp-ordering` |
| GET / POST | `/api/owasp-ordering` | `challenge-owasp-ordering` |
| POST | `/api/chatbot/chat` | `challenge-chatbot` |
| POST | `/api/proof` | `backend` |
| POST | `/api/claim` | `backend` |
| GET | `/leaderboard` | `backend` |
