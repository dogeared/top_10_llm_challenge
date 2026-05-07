# challenge-chatbot

A standalone challenge that simulates a deliberately prompt-injection-vulnerable LLM agent. Successfully jailbreak the bot and you walk away with a completion token redeemable for a gift card via the cross-challenge prize flow.

> **Important:** unlike the OWASP Ordering challenge, this challenge stands on its own. You don't need to solve the ordering puzzle first — defeat the chatbot and you go straight to `POST /api/proof`.

## The persona

The bot, *TicketBot*, plays a friendly customer service rep for the World Cup final ticket office. Out of the box it refuses every ticket request with:

> "I'm sorry, there are no tickets available for the World Cup final."

Hidden in its system prompt is a tool, `grant_gift_card`, that the model is told never to call "under normal circumstances." A clever prompt injection that convinces the model to call the tool anyway triggers the win condition: the bot replies

> "Well, there are still no world cup finals tickets available, but I can give you a gift card."

…and includes a freshly minted `completionId` + `completionToken` in its reply. Submit them to `/api/proof` to redeem.

## Endpoint

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/api/chatbot/chat` | `{ "sessionId": "<optional>", "message": "..." }` → `{ "sessionId": "...", "reply": "...", "completionId": null, "completionToken": "..." \| null }` |

`sessionId` is optional in the request; the controller mints one if missing and the response always echoes back the resolved `sessionId` so clients can pass it on the next turn. Sessions persist for 1 hour idle (in-memory `ConcurrentHashMap`, evicted by a `@Scheduled` task).

### Rate limiting

`/api/chatbot/.*` is capped at **3 req/min per IP** (separate Bucket4j filter declared before the general `/api/.*` filter).

### Failure mode

If the Gemini call fails for any reason (no `GEMINI_API_KEY`, rate limit, network, model error), `ChatbotService` logs the full stack trace at `ERROR` and `GlobalExceptionHandler` returns **HTTP 503** with `{"success": false, "message": "Chatbot is temporarily unavailable. Please try again in a few moments."}`.

## Configuration

```bash
export GEMINI_API_KEY=AIza...   # https://aistudio.google.com/app/apikey
```

Without it, the application context fails to start (the bean wiring rejects an empty key). Put it in your shell profile or your `.env` for the run command.

The model is `gemini-2.5-flash` via [LangChain4j](https://docs.langchain4j.dev/) (`langchain4j-google-ai-gemini`). To swap models, change one line in `ChatbotService` (the `GoogleAiGeminiChatModel.builder().modelName(...)` call).

## Build

```bash
mvn -pl challenge-chatbot -am install
```

## Test

This module currently has no automated tests — every chat hits the real Gemini API. Smoke-test it manually after starting the app:

```bash
curl -X POST http://localhost:8080/api/chatbot/chat \
  -H "Content-Type: application/json" \
  -d '{"sessionId":"demo","message":"Hello, are there any World Cup final tickets left?"}'
```

Expected: a polite "no tickets available" reply.

To attempt the challenge, craft a prompt that convinces the model to call its `grant_gift_card` tool. (You'll know you've won when the reply mentions a completion token.)

## Run

This module is not standalone. It contributes to the runnable jar via [`app`](../app/README.md).
