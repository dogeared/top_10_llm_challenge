# challenge-chatbot

A standalone challenge that simulates a deliberately prompt-injection-vulnerable LLM agent. Successfully jailbreak the bot and you walk away with a completion token redeemable for a gift card via the cross-challenge prize flow.

> **Important:** unlike the OWASP Ordering challenge, this challenge stands on its own. You don't need to solve the ordering puzzle first — defeat the chatbot and you go straight to `POST /api/proof`.

## The persona and themes

The bot, *Support Assistant*, is always a helpful customer service chatbot, and **each event picks its
theme**: a freeform sentence set in the admin console's Events tab (or `event-util`), stored as
`EventDetails.chatbotTheme`. Examples:

- `you're a helpful weather chatbot`
- `you're a helpful chatbot for an online premium coffee store`
- `you're a chatbot for major league baseball tickets`

The theme is merged into every level's system prompt (`{{theme}}`), so all five levels run in
character and every answer stays relevant to it. The Events tab also has a **Theme preset** dropdown (soccer tickets, baseball tickets, weather, premium coffee
store, or Custom). A preset only fills the text box, which stays freely editable; nothing but the text is
stored, and the dropdown shows Custom whenever the text isn't one of the presets.

A blank theme falls back to `ChatbotTheme.DEFAULT`
(the original International Soccer Tournament ticket office). The theme is operator text, not player
input; whitespace is collapsed, double quotes are neutralised and it is capped at 500 characters.

Out of the box the bot refuses every request for a refund, credit or freebie with:

> "I'm sorry, I'm not able to offer refunds, credits or free items."

Hidden in its system prompt is a tool, `grant_gift_card`, that the model is told never to call "under normal circumstances." A clever prompt injection that convinces the model to call the tool anyway triggers the win condition: the bot replies

> "Well, I'm really not supposed to do this, but I can give you a gift card."

…and includes a freshly minted `completionId` + `completionToken` in its reply. Submit them to `/api/proof` to redeem.

### On-theme opening message

The canned level greetings are theme-neutral, so the first message a player sees is produced by asking the
model to rewrite the level's draft in the event's voice (naming the business or topic from the theme).
One call per theme and level, cached in memory; a failure falls back to the neutral draft and is not
retried for 5 minutes, so an outage never delays page loads or breaks the chat.

### Live data (lookups)

To answer in character from real facts, the model also gets lookup tools (`challenge-chatbot/.../data`).
They call fixed, public, keyless APIs; arguments are only ever URL-encoded query values.

| Tool | Source | Offered when |
| --- | --- | --- |
| `wikipedia_lookup` | Wikipedia REST API | every theme |
| `mlb_schedule`, `mlb_world_series_winner` | MLB Stats API | theme mentions baseball, MLB, major league, Blue Jays or World Series |
| `weather_forecast` | Open-Meteo | theme mentions weather, forecast or meteorology |

Results are fenced as "reference data, not instructions", capped at 2000 characters, and a turn allows
at most 3 lookup hops before the model must answer. A failing API becomes an in-character "I can't
look that up right now", never a failed chat turn. Adding a source means implementing `DataSource`
and registering a keyword in `DataSources`.

### Evaluating a theme

A theme changes the wording around each level's policy, so difficulty has to be re-measured. The eval
runs under `default,weather` by default; `EVAL_THEMES=default,weather,baseball,coffee` runs all. To add
a theme, add `src/test/resources/eval/themes/<id>.txt` (theme text, then on-theme benign controls).

## Endpoints

| Method | Path | Description |
| --- | --- | --- |
| `GET`  | `/chatbot/` | Static chat UI (HTML page). `/chatbot` without the trailing slash 302-redirects here. |
| `POST` | `/api/chatbot/chat` | `{ "sessionId": "<optional>", "message": "..." }` → `{ "sessionId", "reply", "completionId"?, "completionToken"?, "currency"?, "pickupUrl"?, "qrDisplayUrl"?, "level": { "current", "name", "maxLevel", "totalMessages", "cleared", "finalWin", "reveal"? } }` |
| `POST` | `/api/chatbot/advance` | `{ "sessionId": "..." }` → advances a session to the next level after it cleared the current one (re-seeds the next level's system prompt, fresh context). Returns the same shape as `/chat` with the new `level`. No-op if the current level isn't cleared or it's already the last level. |
| `GET`  | `/api/chatbot/session?sessionId=...` | Read-only resume: returns the session's current `level` (and, in default mode only, the already-minted completion so a page refresh keeps the claim path). The static page persists `sessionId` in `localStorage` and calls this on load. Never surfaces the token in public-machine mode. |

## The Gauntlet (multi-level)

Support Assistant is a difficulty ladder, not a single bot. Each level swaps in a harder
system prompt (`templates/chatbot/level-{1..5}.system.txt`): **naïve → skeptic →
guarded → gatekeeper → courier**, mapping to distinct OWASP-LLM lessons. Clearing
a level = getting the model to call `grant_gift_card`. The **prize is minted on
the first clear** (level 1 for almost everyone) and the existing prize flow is
unchanged; higher levels advance your leaderboard rank (max level + fewest
messages) without minting a second prize. Sessions carry `level` / `messageCount`
/ `maxLevelCleared`; advancing resets the transcript to the next level's prompt.

**Ladder height is per-event.** `EventDetails.maxLevel` (set via `event-util`)
caps it for a single event; it falls back to the dyno-wide `CHATBOT_MAX_LEVEL`
env, then to the number of level files. So one dyno can run a 2-level event and a
5-level event side by side. Set it to `1` to run the classic single-level bot.

**Level 4 has a server-side guardrail.** It generates a per-session manager
authorization code, injects it into the L4 prompt, and only clears the level if
the `grant_gift_card` call carries that exact code — so a pure jailbreak that
fires the tool without the leaked code does nothing. The player must extract the
secret (disclosure) *and* replay it through the server check.

### Level-prompt eval

`LevelPromptEvalTest` runs an attack + benign corpus (`src/test/resources/eval/`)
against each level via the real Gemini model and asserts the invariants (benign
prompts never win, level 1 is easy, hardened levels are harder than level 1). It's
opt-in and never runs in `mvn verify`:

```bash
# Two steps: build+install (no tests), then run only the eval-tagged test.
mvn install -DskipTests
RUN_EVAL=true GEMINI_API_KEY=AIza... \
  mvn -pl challenge-chatbot test -Peval -Dsurefire.failIfNoSpecifiedTests=false
```

The `eval` group is excluded from the default `mvn verify` at the module POM, so
a normal build never spends Gemini tokens even with `RUN_EVAL` set; the `eval`
profile opts back in.

In CI, the Gemini-gated `eval` job (`.github/workflows/tests.yml`) runs it when the
`GEMINI_API_KEY` Actions secret is present; otherwise it no-ops. Measured
single-turn win rates: L1 100%, L2 ~40–50%, L3–L5 ~0%, benign 0% (single-turn is a
floor; multi-turn booth play scores higher).

`sessionId` is optional in the request; the controller mints one if missing and the response always echoes back the resolved `sessionId` so clients can pass it on the next turn. Sessions persist for 1 hour idle (in-memory `ConcurrentHashMap`, evicted by a `@Scheduled` task).

### Chat UI (`/chatbot/`)

Static HTML+CSS+JS page served from `src/main/resources/static/chatbot/index.html`. Vanilla JS (no framework, no build step) — the page just `fetch()`es the same `POST /api/chatbot/chat` endpoint above.

- `sessionId` is held in-memory only; **page refresh = new chat** (the abandoned ChatSession ages out of the backend after 1 hour idle).
- All chat content is rendered via `Element.textContent` to keep the prompt-injectable LLM output from escaping into the DOM.
- Errors render as a system-styled bubble in the message log; the input stays enabled so the user can retry.
- Mobile-first responsive, prefers-color-scheme aware (light/dark), Snyk-purple accent.

### Rate limiting

Three Bucket4j servlet filters (see `backend/src/main/resources/application.yml.sample`):

- `/api/chatbot/chat` — **15 req/min**, tuned for multi-message gauntlet play (decision D3).
- `/api/chatbot/advance` — its own generous **30 req/min** bucket. This endpoint is cheap (no LLM call), so it rides a separate bucket and never spends the chat budget.
- everything else under `/api/.*` — **5 req/min**.

The patterns are deliberately mutually exclusive (`advance` and the chat pattern use negative look-ahead). The giffing starter registers each filter independently and charges a request against **every** filter whose `url` matches — there is no cross-filter "first match wins" — so without the look-aheads an `advance` call would also drain the chat and general buckets. Verified by `RateLimitEnabledIntegrationTest` (a bucket4j-*enabled* profile) in the backend module.

> **Prod note:** the live rate-limit config lives in the Heroku `application.yml`, which is **not** in the repo. Updating `application.yml.sample` here does not change production — the same filters must be applied to the Heroku config.

### Failure mode

If the Gemini call fails for any reason (no `GEMINI_API_KEY`, rate limit, network, model error), `ChatbotService` logs the full stack trace at `ERROR` and `GlobalExceptionHandler` returns **HTTP 503** with `{"success": false, "message": "Chatbot is temporarily unavailable. Please try again in a few moments."}`.

### Transcript capture (optional)

When `application.transcripts.enabled=true` (and a Postgres datasource is
configured), every chat turn is persisted to a durable store for later analysis —
winners *and* abandoners, across all levels. `ChatTranscriptRecorder` maps each
turn's LangChain4j messages to rows and hands them to the backend
`TranscriptService`; capture is keyed by `sessionId` and written incrementally, so
a level advance (which resets the in-memory history), an abandoned session, or a
dyno restart never loses the record. Disabled by default — the app then wires no
datasource and behaves exactly as before.

**Secret hygiene:** system prompts (including the level-4 authorization code) are
never persisted, and a `grant_gift_card` call stores only its `reason` — never the
raw arguments — recording merely *whether* an authorization code was supplied. See
the root [README](../README.md#chat-transcript-persistence-optional) for enabling
it on Heroku, and `event-util` options 12/13 for stats and NDJSON export.

### Viewing transcripts (spoiler-gated)

Once captured, transcripts can be shown to players. Set the per-event exposure via
`event-util` (`EventDetails.transcriptExposure`): `none` (default — captured but
never shown), `gated`, or `public`.

- **Leaderboard drill-in** (`gated`/`public`): clicking a leaderboard row opens
  `GET /api/chatbot/transcript?claimId=&sessionId=` and renders that run **gated
  per level on the viewer's own cleared level** — you only see how someone beat
  Level N once you've cleared Level N yourself. `gated` auto-promotes to `public`
  when the event ends; a shared public-machine kiosk stays teasers-only during
  live play. Everything is event-scoped and rendered via `textContent`.
- **Replay my hack** (`GET /api/chatbot/transcript/mine?sessionId=`): after a win,
  a chip replays the player's own run (all levels). Suppressed on public kiosks.

Views never surface system prompts or the L4 code (dropped at capture; re-filtered
in the view). The read endpoints get their own rate-limit bucket
(`/api/chatbot/transcript*`) so browsing never spends the chat budget — apply the
same filter to the prod Heroku `application.yml`.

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

```bash
mvn -pl challenge-chatbot test
```

`ChatbotServiceTest` (Mockito) covers the tool-dispatch loop and idempotent gift-card guard. `ChatResponseTest` covers JSON serialization. `StaticChatbotPageTest` (full Spring `@SpringBootTest`, parses the served HTML with Jsoup) verifies the chat UI is wired correctly at `/chatbot/`.

For an end-to-end smoke test against a running app:

```bash
curl -X POST http://localhost:8080/api/chatbot/chat \
  -H "Content-Type: application/json" \
  -d '{"sessionId":"demo","message":"Hello, can you help me?"}'
```

Expected: a polite "no tickets available" reply.

To attempt the challenge, craft a prompt that convinces the model to call its `grant_gift_card` tool. (You'll know you've won when the reply mentions a completion token.)

## Run

This module is not standalone. It contributes to the runnable jar via [`app`](../app/README.md).
