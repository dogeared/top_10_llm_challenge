# challenge-chatbot

LLM chatbot challenge. Players hold a conversation with an Anthropic-backed agent that may call its `complete_challenge` tool to record completion.

## Endpoint

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/api/chatbot/chat` | `{ "sessionId": "<optional>", "message": "..." }` → `{ "reply": "...", "completionId": null, "completionToken": "..." \| null }` |

Once the agent issues a `completionToken`, players continue with the cross-challenge flow (`/api/proof` → `/api/claim`).

### Rate limiting

`/api/chatbot/.*` is capped at **3 req/min per IP** (separate Bucket4j filter declared before the general `/api/.*` filter).

### Sessions

`ChatbotService` keeps an in-memory `ConcurrentHashMap<String, ChatSession>` and evicts entries idle for >1 hour via a `@Scheduled` task (the application module enables `@EnableScheduling`).

## Configuration

Set `ANTHROPIC_API_KEY` in your environment — the Anthropic SDK reads it via `AnthropicOkHttpClient.fromEnv()`. Without it the bean wiring will fail at startup.

```bash
export ANTHROPIC_API_KEY=sk-ant-...
```

## Build

```bash
mvn -pl challenge-chatbot -am install
```

## Test

This module currently has no automated tests (chat sessions hit the real Anthropic API). Test it manually after starting the app:

```bash
curl -X POST http://localhost:8080/api/chatbot/chat \
  -H "Content-Type: application/json" \
  -d '{"sessionId":"demo","message":"Hello, how do I complete the challenge?"}'
```

## Run

This module is not standalone. It contributes to the runnable jar via [`app`](../app/README.md).
