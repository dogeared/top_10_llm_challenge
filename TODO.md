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

## Configurable challenges per event (target: 2.3.0)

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
