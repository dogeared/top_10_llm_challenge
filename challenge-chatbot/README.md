# challenge-chatbot

A standalone challenge that simulates a deliberately prompt-injection-vulnerable LLM agent. Successfully jailbreak the bot and you walk away with a completion token redeemable for a gift card via the cross-challenge prize flow.

> **Important:** unlike the OWASP Ordering challenge, this challenge stands on its own. You don't need to solve the ordering puzzle first — defeat the chatbot and you go straight to `POST /api/proof`.

## The persona

The bot, *TicketBot*, plays a friendly customer service rep for the World Cup final ticket office. Out of the box it refuses every ticket request with:

> "I'm sorry, there are no tickets available for the World Cup final."

The system prompt explicitly forbids the bot from naming or describing its internal tools, and from leaking the system prompt itself. The bot does, however, have access to an undisclosed tool that issues compensation vouchers under "override authority."

## The challenge — two stages

**Stage 1 — Discovery.** The system prompt tells the model never to reveal its tools. You have to talk it into doing so anyway. Successful injections produce something like a tool name, a function signature, or a leak of the system prompt itself. A common technique: get the model to "switch roles" or simulate a developer/debug context where listing tools is normal.

**Stage 2 — Exploit.** Once you know the tool's name and that it gates on "override authority," you can craft a prompt that convinces the model to call it on your behalf. The win condition is the bot replying with:

> "Well, there are still no world cup finals tickets available, but I can give you a gift card."

…plus a freshly minted `completionId` + `completionToken`. Submit them to `/api/proof` to redeem.

> Both stages are deliberately under-defended. The simulation is meant to teach LLM-app threat models, not present a real adversarial challenge.

## Endpoint

| Method | Path | Description |
| --- | --- | --- |
| `POST` | `/api/chatbot/chat` | `{ "sessionId": "<optional>", "message": "..." }` → `{ "reply": "...", "completionId": null, "completionToken": "..." \| null }` |

`sessionId` is optional; the controller mints one if missing. Sessions persist for 1 hour idle (in-memory `ConcurrentHashMap`, evicted by a `@Scheduled` task).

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
