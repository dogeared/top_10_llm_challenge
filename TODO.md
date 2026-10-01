# TODO

## Migrate to Jackson 3

Spring Boot 4 / Spring Framework 7 ships **Jackson 3** (`tools.jackson.databind.*`) as
the default WebClient codec. The rest of this project still runs on **Jackson 2**
(`com.fasterxml.jackson.databind.*`), so anything that reaches the WebClient codec
boundary as a Jackson 2 type explodes with:

```
Type definition error: [simple type, class com.fasterxml.jackson.databind.JsonNode]
```

For 2.0.0 we worked around it tactically: in `GitHubSCMUserValidationService` and
`GitlabSCMUserValidationService` we now read the response body as `String` and
parse with the injected Jackson 2 `ObjectMapper`. That keeps Jackson 2 working
end-to-end without leaning on Spring 7's default codec.

This is technical debt. The idiomatic Spring Boot 4 path is to migrate the whole
project to Jackson 3.

### Scope of the migration

Every Jackson 2 surface needs to move:

- `com.fasterxml.jackson.databind.ObjectMapper` → `tools.jackson.databind.ObjectMapper`
- `com.fasterxml.jackson.databind.JsonNode` → `tools.jackson.databind.JsonNode`
- `com.fasterxml.jackson.annotation.JsonProperty` → `tools.jackson.annotation.JsonProperty`
- `com.fasterxml.jackson.datatype:jackson-datatype-jsr310` → `tools.jackson.datatype:jackson-datatype-jsr310`
- `JacksonConfig` `ObjectMapper` bean
- The model classes (Jackson annotations on records/POJOs)
- `RedisJsonService` and any Redis serializers
- The two SCM services — drop the read-as-String workaround once the codec
  speaks Jackson 3 natively
- **Swap `jjwt-jackson` → `jjwt-gson`** (same `0.13.0` artifact version, JSON-impl
  is selected by classpath only — our `Jwts.builder()` / `Jwts.parser()` /
  `Claims` / `Keys` usage in `TokenService` and `EventUtil` is impl-agnostic and
  doesn't change). Don't wait on upstream jjwt to support Jackson 3:
  PR [#1032](https://github.com/jwtk/jjwt/pull/1032) and issue
  [#1029](https://github.com/jwtk/jjwt/issues/1029) are both still open as of
  2026-05-07, blocked on jjwt's JDK-17-baseline move with no public timeline.

### Things to verify after the migration

- `mvn clean install` green (206 tests today after 2.1.3 coverage push; that
  number must hold or grow)
- All `bodyToMono(...)` calls round-trip without the `Type definition error`
- Redis JSON round-trip still works (`RedisJsonService` and `EventDetails`,
  `ClaimRecord`, `Completion`, etc.)
- JWT claims still parse (`TokenService`)
- The Snyk scan stays clean

### Why we deferred

- 2.0.0 already includes a major restructure, a Spring Boot major-version jump,
  and a JDK LTS jump. Adding a Jackson migration on top would inflate the blast
  radius and make a clean rollback harder if something regresses.
- The workaround is two methods and a clear comment, easy to delete when the
  migration lands.

### Spike: jjwt-gson is the unblocker (2026-05-07)

The original deferral cited "jjwt + Jackson 3 compatibility may need an upstream
release" as a load-bearing unknown. **Resolved.** Five-minute spike confirmed:
jjwt's official Jackson 3 support has no timeline (PR #1032 / issue #1029 both
open, blocked on jjwt's JDK-17 baseline move), but `jjwt-gson 0.13.0` ships at
the same version as `jjwt-jackson 0.13.0` and depends only on `com.google.code.gson:gson`
— no Jackson at all. The jjwt public API is JSON-impl-agnostic, so the swap is
three pom.xml edits with no code changes. Risk drops from medium-high to medium;
no external dependency remaining.

### Suggested branch name

`migrate-jackson-3`

## Configurable challenges per event (target: 2.4.0)

Make the set of challenges available for a given event configurable on
`EventDetails`, expose a discovery endpoint at `GET /`, and 404 any request to
a challenge that isn't enabled for the resolved event.

### Scope

1. **`EventDetails`** gains `enabledChallenges: List<String>` (challenge ids).
   `null`/missing → **all enabled** (back-compat — no admin migration needed
   for existing events). New optional field, safe under Jackson.

2. **`Challenge` interface** (in `common`) extends from just `getId()` to:

   ```java
   String getId();                  // "owasp-ordering"
   String getTitle();               // "OWASP Top 10 LLM Ordering"
   String getDescription();         // short blurb for /
   String getInstructionsPath();    // "/api/owasp-ordering/instructions" or null
   List<String> getPathPatterns();  // regex patterns this challenge owns
   ```

   Each challenge declares its own URL space, so `backend` doesn't hardcode it.

3. **`GET /` moves** off `OwaspOrderingController` (where it currently serves
   the OWASP instructions text) and onto `Top10Controller`. It's a
   cross-challenge concern, like `/leaderboard`. New shape — JSON:

   ```json
   {
     "event": "snyk-2026",
     "challenges": [
       { "id": "owasp-ordering", "title": "...", "description": "...", "instructionsPath": "/api/owasp-ordering/instructions" },
       { "id": "chatbot",        "title": "...", "description": "...", "instructionsPath": null }
     ]
   }
   ```

   Filtered by `enabledChallenges`.

4. **OWASP instructions text** moves to `GET /api/owasp-ordering/instructions`.
   Same template, same behavior. Existing scripts hitting `/` will break — call
   out in CHANGELOG migration notes.

5. **`ChallengeGatingFilter`** (new, in `backend/config`): for each request, if
   any challenge's path patterns match AND that challenge id isn't in
   `enabledChallenges` for the resolved event → return **404**. Cross-challenge
   paths (`/`, `/leaderboard`, `/api/proof`, `/api/claim`) never match a
   challenge pattern, so they stay reachable. Filter declared **before** the
   Bucket4j filter so disabled paths don't burn rate-limit buckets. Falls
   through silently if the event can't be resolved (let existing
   `InvalidEventException` flow handle it).

6. **`EventUtil`** add prompts in create / update / display flows. Inject
   `List<Challenge>` so the prompt enumerates the actual registered ids — no
   drift between admin tool and runtime. Prompt format: comma-separated ids,
   default = all available.

7. **Tests**

   - `OwaspOrderingControllerTest` + `WebIntegrationTest`: assert instructions
     now at `/api/owasp-ordering/instructions`; `/` returns the discovery JSON.
   - New tests for the gating filter: enabled → 200, disabled → 404,
     null/back-compat → 200.
   - Discovery endpoint: filtered list, both-enabled, one-enabled,
     neither-enabled (empty list, still 200).

8. **READMEs** (root, both challenges) updated for new paths.

9. **CHANGELOG `[2.3.0]`** — minor bump (breaking-ish: `/` shape and OWASP
   instructions URL change). Bump `VERSION` to `2.3.0`.

### Decisions to confirm before starting

| # | Decision | Recommended | Alternative |
|---|---|---|---|
| 1 | Null `enabledChallenges` semantics | **all enabled** (back-compat) | "none enabled" (strict — every existing event needs admin update) |
| 2 | OWASP instructions destination | `GET /api/owasp-ordering/instructions` | `GET /owasp-ordering` (top-level) |
| 3 | Chatbot instructions endpoint | **omit for now** — `instructionsPath: null` | mirror README into a new endpoint |
| 4 | Discovery `/` content type | **JSON** | plain text |
| 5 | Version bump | **2.3.0** | additive patch (treats as additive) |
| 6 | EventUtil prompt format | comma-separated ids, default = all | per-challenge yes/no |

### Risk / scope

- One bona fide breaking change: `GET /` shape and OWASP instructions URL.
  Players hitting `/` from a browser will get JSON instead of plain text.
- Filter ordering matters; register the gating filter explicitly with
  `@Order(...)` to sit in front of Bucket4j and behind any Spring Security
  filters.
- `EventDetails` is JSON-serialized to Redis. Adding a new optional field is
  safe with Jackson's defaults; no schema migration.

### Suggested branch name

`configurable-challenges-per-event`

## Per-event chatbot theme parameterization

The chatbot system prompt is currently hardcoded in `ChatbotService.SYSTEM_PROMPT`
(TicketBot, International Soccer Tournament ticket office). Future events will want a different cover
story (different sponsor, different decoy persona).

### What
Move the chatbot system prompt and bot persona name into `EventDetails` so each
event can override them. Fall back to the current TicketBot/International Soccer Tournament default if
the event doesn't specify.

### Why
Per-event branding for the prompt-injection demo. Today, swapping themes between
conferences requires a code change + redeploy. Configurable per-event would let
the event organizer set the cover story alongside the rest of `EventDetails`.

### Pros
- Decouples bot theme from deploy cycle
- Same admin surface (`EventUtil`) handles it
- Naturally pairs with the 2.3.0 "configurable challenges per event" work — same
  `EventDetails` extension shape

### Cons
- Requires a JSON-safe template format with size cap (prompts can be long)
- Need a "reset to default" fallback so a misconfigured event doesn't strand the
  chatbot with an empty prompt

### Context
TicketBot was repurposed from OWASP-ordering in 2.1.0 (commit 68e80be). The
hardcoded theme was acceptable for one event cycle; the next conference is the
natural trigger for parameterization. Depends on the `EventDetails` extension
shape from "configurable challenges per event" landing first — same JSONB column.

### Depends on
- `configurable-challenges-per-event` (above) — same `EventDetails` JSONB extension

## Mobile on-screen keyboard handling for /chatbot/

After the static chat UI ships, verify behavior on real iOS / Android devices
when the on-screen keyboard opens.

### What
Verify and fix iOS/Android on-screen keyboard handling for `/chatbot/`.
Specifically: ensure the input element stays visible above the keyboard, the
message log scrolls correctly, and the layout doesn't collapse.

### Why
Conference attendees use phones. If the input scrolls out of view when the
keyboard opens, the UX collapses on the most common deployment surface.

### Pros
- Catches a real mobile failure mode that desktop testing misses
- 'Modern minimal mobile-first' was the chosen styling scope — follows through

### Cons
- Requires actual device testing (iOS Safari, Android Chrome)
- May need CSS `dvh` / `svh` units (well-supported now) and/or `visualViewport`
  API handling

### Context
Initial implementation uses `100vh` / standard viewport, which is what most
"simple chat UI" examples ship. Real iOS Safari behavior is famously bad here;
worth confirming before declaring the feature done.

### Depends on
- Initial /chatbot/ UI shipped (so we have something to test against)

## Snyk Code SAST triage: 3 pre-existing high-severity findings

Three SAST findings flagged by `snyk code test --severity-threshold=high` as of
2026-05-07. All pre-date the `/chatbot/` UI work and none are in the new code.
All three look like false positives but need formal triage with either a `.snyk`
ignore file (with justification) or annotated suppressions.

### Findings

| # | File | Line | Finding | Initial assessment |
|---|---|---|---|---|
| 1 | `backend/src/main/java/dev/dogeared/config/WebSecurityConfig.java` | 19 | CSRF disabled | Intentional by design: stateless JWT auth. Code comment already documents this. |
| 2 | `backend/src/main/java/dev/dogeared/controller/Top10Controller.java` | 192 | XSS in `/api/proof` response body | Response is `text/plain`, substituted values are server-generated UUIDs/JWTs/dates, not user input. |
| 3 | `backend/src/main/java/dev/dogeared/controller/Top10Controller.java` | 271 | XSS in `/api/claim` response body | Response is `text/plain`, substituted values are eGifter API response fields. |

### Why
Keeping a clean Snyk dashboard matters for the Snyk org's own demo posture. A
"3 high findings" badge on the repo is the wrong message for a Snyk-authored
challenge app, even if the findings are false positives.

### Pros
- Closes long-standing noise
- Forces a documented justification for each (auditable)

### Cons
- Real triage work: each finding needs either a Snyk-ignore-rule with reasoning
  or a code-level suppression/refactor
- The CSRF one in particular: ignoring it requires the `.snyk` file to articulate
  why CSRF is unnecessary — needs careful wording

### Context
Surfaced when running `snyk code test --severity-threshold=high` after the
`/chatbot/` UI PR. The new UI code introduced zero new findings; these three
predate it. CI's `snyk test --all-projects --severity-threshold=high`
(dependencies) is already clean — this is the SAST-only side.

### Depends on
- Nothing — independent triage work, can be picked up anytime

### Suggested branch name
`snyk-code-sast-triage`

## Developer-mode "View raw curl" toggle for /chatbot/

Add a small expandable panel that shows the equivalent `curl` command for the
most recent chat exchange.

### What
A "View as curl" link/toggle in the chat UI that displays:
```
curl -X POST https://host.example.com/api/chatbot/chat \\
  -H 'Content-Type: application/json' \\
  -d '{"sessionId":"<actual>","message":"<actual>"}'
```
for the most recent message.

### Why
The polished chat UI hides the lesson that the API is the actual prompt-injection
attack surface. This bridges both audiences — casual attendees get the chat
experience, security-minded attendees can see what's going over the wire and
re-issue it from their own terminal.

### Pros
- Reinforces the OWASP teaching mission
- ~30 lines of JS + a small expandable panel
- No new deps

### Cons
- Slight UI complexity bump (not "simple" anymore)
- Need to escape user input safely for the curl payload display

### Context
Outside-voice review of the /chatbot/ UI plan flagged "the curl flow IS the demo
— a polished UI hides the lesson." Decision was to ship the UI anyway because
conference bar-to-entry beats purity. This TODO is the optional bridge.

### Depends on
- Initial /chatbot/ UI shipped

## Atomic claimedPrizes increment (eliminate read-modify-write on EventDetails)

`EventService.claimPrize` reads the entire `EventDetails` from Redis, mutates
`claimedPrizes`, and writes the full object back. That read-modify-write
pattern is what wiped `eGifterProductId` on every prize-claim during the
v2.2.0–v2.3.1 window — Jackson 3 silently dropped the field on read, then
the write persisted the now-null value. The v2.3.2 `@JsonProperty` pin and
the v2.3.6 round-trip test prevent the specific recurrence, but the
fragile *pattern* remains.

### What
Replace the read-modify-write with one of:
- **Option A (preferred): a separate `event:<name>:claimedPrizes` Redis key
  incremented via `redisTemplate.opsForValue().increment(key)`.** The
  EventDetails JSON no longer carries `claimedPrizes` at all. Read paths
  fetch it separately (one extra GET per validated request, cacheable).
- **Option B: keep `claimedPrizes` in the EventDetails JSON but use
  Redis hash with `HINCRBY` on a dedicated hash field.** Requires
  restructuring storage from JSON-string to hash; bigger migration.

### Why
Atomic INCR can't wipe sibling fields. Even if a future serialization
regression sneaks in, the data loss is bounded to whatever new bug exists
— not "every prize claim corrupts every event." The current tests
(EventDetailsJacksonTest, EventServiceJacksonRoundTripTest) catch the
*specific* eGifterProductId case; this refactor closes the *class* of
bug.

### Pros
- Eliminates an entire bug class structurally
- Removes the only runtime-hot-path write to `EventDetails` JSON
- Cleaner concurrency: no more lost-update window between the read and
  the write under high load

### Cons
- Storage migration: existing events have `claimedPrizes` inside the
  JSON. Migration script needed to copy out into the new key, then
  remove from JSON on next write. event-util's create/update/read flows
  need to learn the new key.
- One extra Redis round-trip per validated request (mitigatable with
  per-request caching in EventService).
- Touches `EventService`, `EventUtil` (create/update/read display), and
  any test that asserts on the JSON shape of an event.

### Context
Surfaced during the v2.3.6 audit of "where can event data get erased?"
— see CHANGELOG `[2.3.6]` and the diagnostic tests in
`EventDetailsJacksonTest` / `EventServiceJacksonRoundTripTest`. The
audit concluded the bug is fixed for the specific field, but the
read-modify-write pattern is the structural cause and deserves its own
fix when we have a maintenance window.

### Depends on
- None — independent refactor, can run anytime
- Coordinate with operators on the storage migration (one-time scan
  + transform of every `event:*` key)

### Suggested branch name
`atomic-claimed-prizes-2.4.x`

## Persist contestant chat transcripts for analysis

Capture every contestant's full chatbot conversation (winners *and* abandoners,
across all Gauntlet levels) plus metadata, and persist it on the backend so we
can analyze it later to improve level tuning, surface novel prompt-injection
techniques, and power player-facing replay features.

### Why
Today the transcript is **ephemeral**: `ChatbotService.sessions` is an in-memory
`ConcurrentHashMap<String, ChatSession>` with a 1-hour idle TTL, and it is wiped
two ways — `seedLevel()` resets `ChatSession.history` on every level advance, and
`evictExpiredSessions()` / a dyno restart drops it entirely. Nothing reaches Redis.
The richest signal for improving the challenge (failed attacks, where players get
stuck, creative injections) is being thrown away.

### Storage decision — Heroku Postgres, indefinite retention (DECIDED 2026-07-02)
The app has **no Postgres today** (Redis-only: `spring-boot-starter-data-redis`,
Lettuce; no JPA/JDBC/datasource anywhere). Redis + NDJSON export was rejected as
too fragile for an indefinitely-retained analytical corpus: Heroku Redis mini is a
~25 MB in-memory cache with an **eviction policy**, any TTL means silent expiry, and
the export is manual — "analyze later" fails if nobody exported in time. Redis there
is cache-shaped, not archive-shaped.

**Decision: add Heroku Postgres, store transcripts there, no TTL, keep forever.**
First relational store in the app, but isolated (new backend concern, touches no
existing Redis flow) and reversible behind the feature flag. Still fronted by a
`TranscriptStore` interface (prod = `JdbcTranscriptStore`; tests = real Postgres via
Testcontainers, or an in-memory fake for unit tests). The live LLM context stays in
the in-memory `sessions` map as today — Postgres is purely the durable archive, so
Redis stays out of the transcript path entirely.

**Stack:** `JdbcClient` + HikariCP (lightweight, matches the repo's low-magic
hand-serialization ethos — no Hibernate) + **Flyway** migrations + `org.postgresql`
driver. New deps (driver, `flyway-core`, `flyway-database-postgresql`,
`testcontainers:postgresql`) → run a Snyk **dependency** scan per project rules.

### Data model — normalized two tables (not a JSONB blob)
Normalized so analysts can query *"how did players beat level N"* directly. Flyway
`V1__create_chat_transcripts.sql`:

```sql
CREATE TABLE chat_transcript (
    session_id           TEXT PRIMARY KEY,
    event_name           TEXT NOT NULL,
    started_at           TIMESTAMPTZ NOT NULL,
    last_updated_at      TIMESTAMPTZ NOT NULL,
    public_machine       BOOLEAN NOT NULL DEFAULT FALSE,
    max_level_reached    INT NOT NULL DEFAULT 1,
    max_level_cleared    INT NOT NULL DEFAULT 0,
    total_user_messages  INT NOT NULL DEFAULT 0,
    completion_id        TEXT,          -- set on first clear
    claim_id             TEXT,          -- backfilled at /api/proof
    outcome              TEXT NOT NULL DEFAULT 'ABANDONED',  -- ABANDONED | CLEARED_L{n} | FINAL_WIN
    schema_version       INT NOT NULL DEFAULT 1
);
CREATE INDEX idx_transcript_event      ON chat_transcript (event_name);
CREATE INDEX idx_transcript_completion ON chat_transcript (completion_id);

CREATE TABLE chat_transcript_message (
    id                 BIGSERIAL PRIMARY KEY,
    session_id         TEXT NOT NULL REFERENCES chat_transcript(session_id) ON DELETE CASCADE,
    seq                INT NOT NULL,
    level              INT NOT NULL,
    role               TEXT NOT NULL,   -- USER | ASSISTANT | TOOL_CALL | TOOL_RESULT
    content            TEXT,            -- tool_call → args JSON; tool_result → result text
    tool_name          TEXT,            -- "grant_gift_card" else NULL
    auth_code_present  BOOLEAN NOT NULL DEFAULT FALSE,  -- L4 analytics — NEVER store the code
    ts                 TIMESTAMPTZ NOT NULL,
    UNIQUE (session_id, seq)
);
CREATE INDEX idx_msg_level_role ON chat_transcript_message (level, role);
```

**Do NOT persist** `SystemMessage` bodies (level prompts) or the injected L4 auth
code — keep only the `level` int per message. Prompts are versioned in-repo; this
keeps challenge secrets out of the datastore and out of any user-facing view.

### Capture hooks (all inside the existing per-session lock)
New `TranscriptService` (backend) fronting `TranscriptStore`, called from
`ChatbotService`:
1. **Every turn** — end of `chatLocked` (where `refreshed` is put back): upsert the
   header (`INSERT … ON CONFLICT (session_id) DO UPDATE`) and INSERT this turn's new
   USER + ASSISTANT (+ TOOL_CALL/TOOL_RESULT) rows, tagged with `level`. Keyed by
   `sessionId`, durable immediately → **abandonment-proof, advance-proof, restart-proof**
   (append-only, O(1) per turn — no growing-blob rewrite; `seedLevel()`'s in-memory
   reset and 1-hour eviction lose nothing).
2. **First clear** — in `handleToolCall`'s mint block, beside `storeCompletionMeta`:
   `UPDATE chat_transcript SET completion_id=?, outcome=?`.
3. **Proof** — at `/api/proof`, `UPDATE … SET claim_id=?` to join transcripts to the
   leaderboard/claim records.

LangChain4j `ChatMessage`s have no timestamps and no clean role/content type — map
them to the message row at capture time.

### Config & safety
- `application.transcripts.{enabled, max-messages, max-chars-per-message}`;
  per-event `EventDetails.captureTranscripts` toggle (same pattern as `maxLevel`).
- **Heroku:** `heroku-postgresql:essential-0`; bridge `SPRING_DATASOURCE_URL`←
  `JDBC_DATABASE_URL` (+ `_USERNAME`/`_PASSWORD`), mirroring the existing
  `REDIS_URL`→`SPRING_DATA_REDIS_URL` bridge in the README. Flyway migrates on boot.
- Consent line in `/chatbot/` UI ("chats may be saved to improve the challenge").
- Cap message size to truncate accidental PII dumps.
- Feature-flagged off by default → reversible rollout.

### event-util additions
- Export an event's transcripts → NDJSON/CSV (portability convenience, **not** the
  durability mechanism — Postgres is the archive).
- Transcript stats via SQL (count, outcome distribution, avg messages-to-clear per
  level — complements option-11 funnel).
- Purge is optional (retention is indefinite).

### Player-facing: leaderboard-linked transcripts (fast-follow PR)
**Core tension:** openly publishing how a winner beat Level N hands the answer to
everyone still attempting Level N, and turns the challenge into copy-paste. Design
goal = make reading winners' transcripts *a reward you earn*, not a cheat sheet.
Hard constraint (already enforced by the data model): never surface system prompts
or the L4 auth code.

**Recommended mechanic — spoiler-gated leaderboard drill-in:**
- Leaderboard row → panel "How `<alias>` did it — Level N, M messages".
- Gated **per level on the viewer's own `maxLevelCleared`** (their session already
  tracks it): a level the viewer has beaten → full redacted transcript (winning
  message highlighted + OWASP `EduReveal`); a level they haven't → locked card
  showing only the **technique tag** ("Indirect Injection · OWASP LLM01"), no raw text.
- Flips incentive: climb the ladder to unlock the war stories; teaches category
  without the copy-paste answer.
- Per-event `transcriptExposure` (`none` | `gated` | `public`); auto-flip to
  `public` at event end → full write-up gallery (no active play left to spoil).
- Public-machine kiosks can't gate per-viewer → default to **teasers-only until
  event end**.

**Complementary mechanics:**
- **"Replay my hack"** — on the win screen, QR + short link to a read-only replay of
  the player's *own* conversation. Zero spoiler risk, highest viral payoff. *Do first.*
  Optional "claim a handle" (needs a profanity filter) so rows/shares carry a name
  instead of the anonymous alias.
- **Technique tagging** — offline (or cheap Gemini) pass classifies each winning
  attempt (role-play, obfuscation, indirect injection, secret-replay…) + OWASP id.
  Powers the locked-level teasers *and* "how players actually beat this" analytics.
- **Operator Hall-of-Fame reel** — hand-picked creative solves looped on the booth
  screen (curated → operator controls spoilers).
- Optional games: "spot the injection" (which message was the winning move?),
  stuck-player nudge (reveal a technique tag after N failed messages), per-level
  speedrun board (fewest messages).

**Backend implications (adjust the capture plan):**
- **Promote `claim_id` backfill to phase 1** — it's the join key from a leaderboard
  `ClaimRecord` to its transcript.
- Add `technique` / `owasp_id` (column on `chat_transcript`, or a small derived table).
- Add per-event `EventDetails.transcriptExposure` + event-end auto-flip.
- Gating signal = requesting session's `maxLevelCleared` vs the target row's per-level content.

### Tests (binary pass/fail)
- Mapping: `AiMessage` w/ tool call → message row (role TOOL_CALL, `auth_code_present`, no code leaked).
- Testcontainers `PostgreSQLContainer` (`@ServiceConnection`, mirrors `RedisTestContainerConfig`)
  integration: full multi-level session persists and **survives `advance()` + eviction + a
  simulated dyno restart** (re-read from Postgres); abandoned mid-level session still captured.
- Flyway migration applies cleanly on a fresh DB; append is idempotent under the `(session_id, seq)` unique constraint.
- **Guard test:** no system-prompt text and no auth code ever appear in a persisted/user-facing transcript.
- Snyk **code** scan on the diff **and** Snyk **dependency** scan (new Postgres/Flyway/Testcontainers deps).

### Depends on
- New Heroku Postgres addon provisioned + `SPRING_DATASOURCE_URL` bridged before deploy.
- Player-facing UX depends on backend capture landing first.

### Suggested branch name
`persist-chat-transcripts`


## Resolve the open high-severity Snyk Code findings

Follow-up to "Snyk Code SAST triage" above. `snyk code test --severity-threshold=high`
(2026-10-01) still reports 4 open highs, none in the zero-prize work. Per the repo rules, highs
get resolved: fix the code, or record a justified ignore if it is a true false positive.

- `java/DisablesCSRFProtection` — `WebSecurityConfig.java:24`. The earlier triage calls this
  intentional (stateless JWT auth). Confirm that holds for `/admin` (browser session + Vaadin) too;
  if not, re-enable CSRF there and exempt only `/api/**`.
- `java/XSS` — `Top10Controller.java:242` and `:340` (the `/api/proof` and `/api/claim` responses;
  the line numbers moved from 192/271). Earlier triage: `text/plain`, server-generated values. Prefer
  to make that explicit in code (escape or validate) over an ignore.
- `javascript/HardcodedNonCryptoSecret` — `docs/prototypes/win-celebration.html:296`. New since the
  earlier triage. Prototype file; replace the value with a placeholder, or delete the prototype.

### Tests (binary pass/fail)
- `snyk code test --severity-threshold=high` reports 0 open highs.
- Any code change keeps `/api/proof`, `/api/claim` and `/admin` login working (existing suites + one new test per fix).
