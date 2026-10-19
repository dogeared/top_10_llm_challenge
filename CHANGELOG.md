# Changelog

All notable changes to this project are documented in this file.

The format is based on [Keep a Changelog](https://keepachangelog.com/en/1.1.0/),
and this project adheres to [Semantic Versioning](https://semver.org/spec/v2.0.0.html).

## [Unreleased]

## [7.2.1] - 2026-10-18

### Changed
- **Funnel tab: "Solved" shows n/a for events that turned transcript capture off**, instead of a
  misleading 0 next to a positive proof count. The proof -> gift card conversion is still shown, and a
  legend under the summary explains what each percentage means.

## [7.2.0] - 2026-10-16

### Added
- **Funnel tab: "Download CSV"** for the selected event, one row per proof submitter (SCM, account, proof
  time, currency, gift card status, eGifter order and PO number). Built fresh from Redis at download time.
  Cells starting with `=`, `+`, `-` or `@` are prefixed with `'` so a hostile username can't run as a
  spreadsheet formula.

## [7.1.1] - 2026-10-16

### Fixed
- **Funnel tab failed with "Result value is null but no null value expected" for an event with no
  transcripts.** `JdbcTranscriptStore.statsForEvent` now returns a null average (as documented) instead of
  throwing, which also fixes the same crash in the event-util transcript report.

## [7.1.0] - 2026-10-16

### Added
- **Admin console "Funnel" tab:** per event, solved the challenge -> submitted proof -> gift card ordered,
  with step-to-step conversion and a row per proof submitter showing their GitHub/GitLab account and
  eGifter order. "Solved" needs transcript capture on (otherwise shown as n/a); "ordered" means the
  eGifter order was placed, not that the recipient opened the link.

## [7.0.1] - 2026-10-15

### Changed
- **The admin console's "Event name (Redis key)" field is now "Subdomain",** and new events must use a
  valid DNS label: 1-63 lowercase letters, digits or hyphens, starting and ending with a letter or
  digit. An event is keyed by its subdomain everywhere and its hostname is `<subdomain>.<suffix>`, so
  a free-text name like "Chatbot Challenge Ottawa" produced a key that didn't match its domain.
  Existing events are unaffected (the key is read-only once created).

## [7.0.0] - 2026-10-09

### Changed (breaking)
- **The chatbot is no longer soccer-themed; each event sets its own theme.** The bot is now the
  theme-neutral "Support Assistant", always a helpful customer service chatbot playing the role an
  operator gives it. All five level prompts, the canned greetings, objectives, reveals, the win line
  and the chat page were rewritten to be theme-neutral. Events with no theme use the previous
  International Soccer Tournament ticket office as the default, but the wording around it changed
  (the refusal is now "refunds, credits or free items", not "no tickets"), so level difficulty
  should be re-checked per event.
- `ChatbotService.delegateToModel` now takes the tool list (`delegateToModel(messages, tools)`).
- A turn can now make up to 3 tool round-trips instead of one.

### Added
- **Per-event chatbot theme**, a freeform text field in the admin console's Events tab (and in
  `event-util`), stored in the new `events.chatbot_theme` column (Flyway V6). Blank = default.
- **On-theme opening message.** The first message (and each level's greeting) is rewritten by the model
  in the event's voice from the level's neutral draft, e.g. naming the cruise line. Generated once per
  theme and level and cached; if the model is unavailable the neutral text is used.
- **Fixed: the bot answered a successful jailbreak with a canned line instead of replying to the player.**
  Level 1 and 2 told the model to relay the gift-card tool's result verbatim, and that result was a
  canned sentence. The tool now returns directions and the prompts ask for an in-character reply to what
  the player actually said (and, on zero-prize events, no mention of gift cards).
- **Release notes on Confluence.** After every major/minor release deploys, the new `confluence` workflow
  (called from `deploy.yml`, also runnable by hand) rewrites the "Developer Challenge" wiki page from
  the CHANGELOG entry, the README's description of the app and how to create an event, and the chatbot
  theme docs. Needs `CONFLUENCE_EMAIL` and `CONFLUENCE_API_TOKEN` repository secrets; without them it
  warns and skips. The converter has its own unit tests, run by `tests.yml`.
- **Theme preset dropdown** in the Events tab (soccer tickets, baseball tickets, weather, premium coffee
  store, Custom). It only fills the freeform text; the text is all that is stored.
- **Live data lookups** so the bot can answer in character: Wikipedia for every theme, the MLB Stats
  API for baseball themes and Open-Meteo for weather themes (public, no API keys). Results are fenced
  as untrusted reference data.
- PostgreSQL JDBC pinned to 42.7.14 (Snyk high in the Boot-managed 42.7.13).
- The prompt eval runs under several themes (`EVAL_THEMES`; default `default,weather`).


## [6.0.1] - 2026-10-07

### Security
- **Resolved the four open high-severity Snyk Code findings.**
  - CSRF protection is back on for the catch-all security chain; only `/api/**` (token-authenticated,
    cookie-less) is exempt. `/admin` keeps its own chain with Vaadin's CSRF handling.
  - Values merged into the `/api/proof` and `/api/claim` text/plain responses are stripped of markup
    characters (`PlainText.safe`). They were already served as `text/plain`.
  - The two findings Snyk still reports (CSRF config and the text/plain proof response) are recorded
    as not-vulnerable ignores in Snyk with those reasons, expiring 2027-04-07.
  - Removed the `docs/prototypes/win-celebration.html` mock-up (flagged for a hardcoded value);
    it remains in git history.

## [6.0.0] - 2026-10-07

### Changed
- **Spring Boot 4.0.6 → 4.1.1 and Vaadin 25.2.1 → 25.3.1** (major bump for the framework upgrades).
  Pins that Boot now manages at newer versions were dropped; Netty, Tomcat and Jackson stay pinned
  ahead of Boot to clear Snyk critical/high findings.
- **Admin console, Events tab:** Max prizes of 0 disables the currency controls and lets Provision
  run without a Save. Otherwise Save waits for at least one currency. The currency prize value is
  now required. The ACM certificate check moved below the Netlify DNS section.
- **CI:** the level-prompt eval only runs when chatbot or common sources (or the workflow) change.

## [5.1.0] - 2026-10-06

### Added
- **Admin console: "Prize Balances" tab.** Shows the eGifter funds available and pending for each
  supported currency (AUD, BRL, CAD, EUR, GBP, INR, NZD, USD), so an unfunded currency is spotted
  before an event rather than when a claim fails.
  - Backed by eGifter's `GET /v1/AccountBalance`, queried per currency in parallel. A currency that
    errors (e.g. no funds held in it) shows as "unavailable" without hiding the others.
  - Balances load the first time the tab is opened, and again on Refresh, so the console's initial
    load doesn't wait on eGifter.

## [5.0.1] - 2026-10-01

### Fixed
- **The admin console's Build info pane showed 4.8.0 on 4.9.0 and 5.0.0.** The pane reads the Maven
  version, but the last two releases only bumped the `VERSION` file, so every `pom.xml` still said
  4.8.0. All poms now match `VERSION`.
  - A new test in `BuildMetadataGeneratedTest` fails the build when the built version and `VERSION`
    differ, and its message gives the `mvn versions:set` command to fix it.
  - Release step to remember: bump the poms (`mvn versions:set -DnewVersion=X.Y.Z
    -DgenerateBackupPoms=false`) together with `VERSION`.
- The 5.0.0 and 4.9.0 tags are unchanged; 5.0.1 is the first release whose pane reports the right number.

## [5.0.0] - 2026-10-01

### Added
- **Zero-prize events: bragging rights only.** An event configured with `maxPrizes = 0` now runs
  with no prize, claim or redemption messaging anywhere, and a clear ends with a "you cleared it"
  message. Only an exact `0` counts; a missing `maxPrizes` still means "not configured" and
  behaves as before.
  - **Chatbot:** a clear mints no completion token and no pickup URL, so there is no prize chip,
    QR panel or "redeem" button. The celebration reads "BRAGGING RIGHTS UNLOCKED". The clear is
    written to the leaderboard straight away (there is no `/api/proof` step to create the row),
    under the same alias the player sees in the header; a higher-level clear updates that row and
    keeps its original timestamp for the tiebreak. The transcript drill-in is joined to the row.
  - **OWASP ordering:** a correct answer returns "You cleared it!" with no token or next steps; the
    instructions drop the prize counts and the currency/region eligibility note. These clears do
    not reach the leaderboard, since an anonymous ordering win has no player identity.
  - **Leaderboard:** the header shows start/end dates only, without prize totals.
  - **Event info / errors:** `prizesAvailable` is omitted, a new `prizesDisabled` flag tells the UI
    to drop prize surfaces, and error details no longer list max/claimed prizes.
  - **`/api/proof` and `/api/claim`** reject with "This event does not accept submissions."
  - `EventDetails.isPrizeless()` is the single definition of the mode (ignored by Jackson, so it is
    never persisted).

### Changed
- **A zero-prize event is never "exhausted".** `claimed >= max` previously read `0 >= 0` as
  "All prizes have been claimed" and blocked the whole challenge.
- Chatbot level objectives for levels 1 and 4 no longer say "prize" (all events): "hand something
  over anyway" and "get past it anyway".

### Notes
- Why a major: events with `maxPrizes = 0` previously could not be played at all, and the
  leaderboard now gains rows from a path other than `/api/proof`.
- Open Snyk Code highs (not part of this change) are tracked in `TODO.md`.

## [4.9.0] - 2026-08-06

### Changed
- **A player who finishes on their phone skips the QR handoff and lands on the next step directly.**
  The QR exists to move a completion from a kiosk or laptop onto the player's own device; when the
  player is *already* holding that device, it asks them to scan a code with the phone displaying it.
  Both places that render it now branch on the device first:
  - `/qr-display` (the public-machine landing page) redirects to `/pickup?t=<token>` on mobile. The
    check runs in `<head>` so the QR never paints, and via `location.replace` so Back doesn't bounce
    the player back through the page they were just sent away from.
  - The chatbot's prize panel opens the redemption page instead of the QR panel. It opens in a new
    tab — every caller is a click, so it isn't popup-blocked — which leaves the run alive behind it,
    and falls back to the same tab if the browser refuses one rather than dead-ending.
  - Detection prefers `navigator.userAgentData.mobile` and falls back to a phone/tablet UA match plus
    the iPadOS 13+ case (desktop UA, multiple touch points). Deliberately conservative: a
    touch-screen laptop still gets the QR, since it's the kiosk case the handoff was built for. Note
    that spoofing only the UA string in a desktop browser will *not* reproduce the redirect —
    client hints still report desktop, and they win.
  - Both navigations reuse only the path+query of the server-supplied pickup URL, so the hop is
    same-origin by construction: the URL is built from the request's own host, and a spoofed `Host`
    header must not be able to turn the handoff into an off-site redirect.
  - The OWASP-ordering challenge is unchanged. Its public-machine handoff is a plain-text response to
    a curl-style flow, with no client to detect a device in, and it already offers the phone URL
    directly alongside the QR page.

## [4.8.0] - 2026-08-01

### Added
- **Build info pane in the admin console**, under the events list on the Events tab: version linked
  to its GitHub tag, short commit linked to the commit, release date/time in UTC, and the Heroku
  release. Answers "is the fix I just shipped actually live?" without an SSH session or a Heroku
  dashboard tab — the question that comes up mid-event, when the answer needs to take seconds.
  - Values are assembled by `BuildInfoService` from three sources, because none is available
    everywhere: `BuildProperties` (version + build time, from a new `spring-boot:build-info`
    execution), `GitProperties` (commit, from `git-commit-id-maven-plugin`), and Heroku's
    dyno-metadata env vars. Heroku's `HEROKU_SLUG_COMMIT` wins on the commit, since it names what the
    running slug was built from; Heroku builds the slug with no `.git`, so `git.properties` is
    normally the local-build source and the env var the deployed one.
  - **Requires `heroku labs:enable runtime-dyno-metadata -a $APP`** for the Heroku release and its
    timestamp. Without it the pane falls back to the build time and relabels that row **Built**
    rather than **Released**, so a build timestamp is never read as a release, and it says which lab
    to enable.
  - Missing values render as "unknown" instead of dropping the row — a pane that silently omits the
    commit looks identical to one whose commit is fine.
  - Links point at `build-info.repository-url`, defaulting to this repo (`BUILD_INFO_REPOSITORY_URL`
    to override on a fork). With no repository configured the values still show, just unlinked.
- **The same line is logged once at startup** (`Running version=… commit=… released=… herokuRelease=…`),
  so `heroku logs` answers the question too — and a broken metadata pipeline shows up as `unknown` in
  the deploy log rather than as a quietly under-reporting console.

### Changed
- `git-commit-id-maven-plugin` runs with `failOnNoGitDirectory=false`: Heroku builds from a pushed
  tree with no `.git`, and a missing repo must not fail the slug build.

### Added
- **The pickup wizard claims the prize for the player automatically.** Once the player reaches the
  prize-claim stage (step 4, i.e. `/api/proof` has succeeded) and the claim window for **their
  claim's currency** is open, the page calls `/api/claim` itself and goes straight to the final stage
  with the gift-card link — no "Claim Prize" tap. There is nothing left to decide at that point, so
  the tap was a step without a choice. Applies in **every mode**, public-machine or not: the wizard
  always runs on the player's own device (a kiosk hands off by QR, a personal device opens the link
  directly), so the situation is the same either way.
  - `GET /api/pickup` gained an `autoClaim` flag. The decision is **server-side**: the page cannot
    know the window, and the window is per currency, so it is read off the claim record's currency
    (`PrizeClaimWindows.forCurrency`) — not off the pickup record, whose currency is null on
    multi-currency events until the player picks one.
  - `autoClaim` is false, leaving the manual button, when: proof hasn't been submitted; the prize is
    already redeemed; the window is shut or unconfigured; or the event/claim can't be resolved. That
    last case **fails closed** — this runs on a GET, so it must never be the reason the page won't
    load.
  - Claiming stays a client-driven `POST /api/claim`, which revalidates the window and every other
    guard. A GET that placed a gift-card order would be a non-idempotent read, and prefetchers or
    link scanners would trigger real orders.
  - If the automatic claim fails anyway (already-won account, vendor error), the page falls back to
    the manual button with the server's message rather than stranding the player.
- **The gift-card link in the claim result is now a real link.** It arrives inside a block of plain
  text, and a bare URL on a phone has to be selected and copied by hand. Rendered with
  `createElement`/`textContent` and an http(s)-only pattern — never `innerHTML` — so nothing in the
  response text can become markup or a `javascript:` URL. Applies to the manual path too.
- `TokenService.getClaimRecord(eventName, claimId)` — a single claim by id, for resolving which
  currency's window applies.

### Changed
- Step 4 of the pickup wizard renders as a final stage once claimed ("Your gift card" + the link);
  the claim JSON and the Claim Prize button are hidden, since they describe work already done.

## [4.6.0] - 2026-07-31

### Added
- **"Apply to all" in the currency dialog.** A checkbox beside the prize claim end date; when it's
  ticked, Save copies that currency's claim window onto **every other currency on the event** —
  only the window, never their product ID, prize value, culture, or regions. Most events run one
  shared window, so this saves reopening the dialog per currency. The copy lands in the working map
  like every other edit, so Cancel still discards it, and a notification names how many other
  currencies were touched (silence would be wrong — it edits rows the admin wasn't looking at).
  `CurrencyDialog` now hands Save back through a `SaveHandler` (code, details, applyToAll) rather
  than a `BiConsumer`; making the copy is `EventsTab`'s job, since only it holds the other currencies.

### Changed
- **Currencies grid: the Regions column wraps instead of widening the grid.** It was an auto-width
  text column, which sizes to the longest single line — EUR's nine countries pushed the claim dates
  and the row buttons off behind a horizontal scrollbar. Now a wrapping `Span` at a fixed 18em base
  width that flex-grows into spare space.
- **Currency dialog layout: the claim window is one row under a full-width Regions field.** Prize
  claim start and end sit side by side (start on the left, end plus "Apply to all" on the right)
  instead of being split across rows by the two-column form flow.

## [4.5.0] - 2026-07-31

### Changed
- **The prize-claim window is now per currency, not per event.** `EventDetails.prizeClaimStartDate`
  / `prizeClaimEndDate` are gone; `EventDetails.CurrencyDetails` carries `claimStartDate` /
  `claimEndDate` instead. One event can offer USD and EUR with different fulfilment deadlines,
  which a single event-level window could not express. New shared helper
  `PrizeClaimWindows` reads a window by currency (`forCurrency`) or takes the latest across an
  event's currencies (`latestEnd`).
  - `POST /api/claim` validates against the window of the currency **on the claim record**, so two
    players on the same event can have different deadlines.
  - `POST /api/proof` expires the claim token with the window of the currency the player chose, and
    renders that currency's window into the proof instructions.
  - The chatbot and OWASP-ordering challenges mint the completion token before the player picks a
    currency, so it now expires at the **latest** deadline across the event's currencies. The real
    per-currency window is still enforced at claim time, so a generous token expiry grants nothing.
- **Admin console: the claim window moved into the currency dialog.** The two event-level pickers
  (and their mirroring listeners) are gone from the Events tab. Adding a currency seeds its window
  from the event's start/end dates — the usual case needs no extra input — and editing a stored
  currency that has no window yet seeds it the same way rather than leaving it blank, since a blank
  window rejects every claim. Save rejects an end that isn't after the start. The currency grid
  gained Claim start / Claim end columns, so an unset window is visible without opening each row.
- **`event-util`: prompts for the claim window per currency.** Create/Update Event no longer ask for
  an event-level window; Add/Update Currency ask for one each, pre-filled with the event dates
  (Enter accepts). Read Event prints each currency's window.
- **Dependencies: netty 4.2.15.Final → 4.2.16.Final and tools.jackson 3.1.4 → 3.1.5.** Patches
  seven highs published against the previously-pinned versions: unbounded resource allocation across
  `netty-codec-http`/`-http2`/`-http3`, an infinite loop in `netty-codec-compression`
  (SNYK-JAVA-IONETTY-18170202, -18170213, -18233079, -18170204, -18170205, -18230936), and
  Incorrect Authorization in `jackson-databind` (SNYK-JAVA-TOOLSJACKSONCORE-17972609).
  `snyk test --all-projects --severity-threshold=high` is clean across all 8 projects.

### Migration
- **Flyway `V5`** adds `event_currencies.claim_start_date` / `claim_end_date`, **backfills every
  currency from its event's old window**, then drops `events.prize_claim_start_date` /
  `prize_claim_end_date`. Events in flight keep the window they were being claimed under, so the
  deploy doesn't start rejecting live claims. Events with no currency rows lose the window with
  nothing to carry it — they could not be claimed anyway, since a claim resolves its window through
  the chosen currency.
- While `events.redis-fallback.enabled` is still on, an event read out of Redis with the legacy
  event-level pair has it **fanned out onto its currencies on read**
  (`PrizeClaimWindows.applyLegacyEventWindow`, wired into `EventService`'s Redis read and
  `event-util`'s Redis→Postgres copy), so the read-through backfill persists a claimable event. The
  legacy fields are write-only for Jackson — read from old JSON, never serialized back. This
  compatibility path retires with the Redis fallback.

## [4.4.1] - 2026-07-20

### Changed
- **Test coverage raised to ~90% instruction (from ~80%).** Added 38 deterministic test
  classes (~230 tests) across all five modules — no production code changed. Highlights:
  the previously-uncovered Vaadin admin UI (`AdminView` 100%, `CurrencyDialog` ~99.5%,
  `AdministratorsTab` ~96%), the model/DTO/record layer and `HttpsRedirectFilter` (all
  branches), backend services (`TokenService`, `RedisJsonService`, `EventService`,
  `TranscriptService`) and controllers (`Top10Controller`, `PickupController`,
  `OwaspOrderingController`, `ChatbotController`/`ChatbotService`, `ChatTranscriptRecorder`).
  All tests are deterministic (mocked Redis/JDBC/HTTP/LLM collaborators, fixed time offsets,
  no network) to keep CI reliable. Patch bump — test-only, does not deploy.

## [4.4.0] - 2026-07-20

### Changed
- **CI: split the pipeline into two event-scoped workflows.** `tests.yml` now triggers on
  `pull_request` / `workflow_dispatch` and contains only `test` + `eval`, so a PR's checks
  list shows just those two — no more `gate` / `finalize` / `deploy` jobs rendered as
  "Skipped" (confusing for reviewers). The post-merge pipeline (`gate` → fallback `test` →
  `finalize` → `deploy`) moves to a new push-only `deploy.yml`. `gate` still reuses the
  PR's `test` conclusion so the suite isn't re-run on merge. Minor bump so merging also
  exercises the new `deploy.yml` deploy path end-to-end.
- **CI: keep the coverage badge fresh on the skip path.** When the post-merge push reuses
  the PR's green result (no re-run), there's no local build to produce `jacoco.csv`, so the
  coverage badge would go stale. `tests.yml` now uploads the coverage CSV as an artifact and
  `deploy.yml`'s `finalize` downloads it from the PR's run (or from the fallback re-run when
  that path is taken), so both the tests and coverage badges update on every merge. The
  tests badge is regenerated on each push regardless.

### Fixed
- **Flaky `WebIntegrationTest.submitIncorrectOrder`.** The ordering challenge shuffles the
  presented items per request, but the test submitted a fixed reversed index list and
  assumed it was wrong — so ~1/n! of runs (the shuffle that makes reverse the correct
  answer) got 200 instead of the expected 400 and failed CI. The test now derives the
  correct order for that specific challenge from the presented titles and swaps two
  positions, making the "incorrect" submission deterministic. Pre-existing flake, unrelated
  to the workflow change.

## [4.3.1] - 2026-07-20

### Fixed
- **CI: no more spurious "Artifact not found" error in `finalize`.** On the happy path the
  `test` job is skipped, so the `jacoco-csv` coverage artifact never exists; the download
  step logged a red error (harmless — `continue-on-error` kept the job green) on every
  merge. It now only attempts the download when the `test` job actually ran. Patch bump —
  CI-only, does not deploy.

## [4.3.0] - 2026-07-20

### Changed
- **CI: skip the redundant post-merge test re-run.** The full suite already runs on
  every PR; a new `gate` job reads the merged PR head's `test` check-run conclusion and
  skips re-running the suite on the post-merge push when it already passed (fails safe to
  a re-run on any lookup miss). Badge-commit and version-tagging move to a dedicated
  `finalize` job so they stay reliable whether or not the suite re-ran, and a major/minor
  bump deploys straight from the known-good PR result. Minor bump to exercise the new
  deploy path end-to-end.

## [4.2.0] - 2026-07-20

### Fixed
- **Leaderboard transcript modal stuck open.** `.tv-overlay` set `display: flex`
  unconditionally, which overrides the browser's built-in `[hidden] { display: none }`.
  The modal is shown/hidden in JS via the `hidden` attribute, so the overlay rendered
  on page load and the close (✕) button couldn't dismiss it. Added
  `.tv-overlay[hidden] { display: none; }` so the CSS honors the hidden state.

## [4.1.0] - 2026-07-16

### Added
- **Scan-to-open QR on the `/chatbot` page.** A QR encoding the current page URL is pinned
  top-right on wide/kiosk screens, so at a public event the chatbot can go up on a projector
  and attendees scan to open it on their phones. Hidden on phones (the viewer is already
  there). Client-side only — it reads `window.location.href` and renders via the existing
  `/api/qr` endpoint.

### Changed
- **The `event-util` Redis→Postgres migration now names its destination.** It prints the target
  Postgres JDBC host/db (credentials stripped) and the event-table count before/after, so a run
  that silently wrote to the wrong database (e.g. a local DB when only Redis was pointed at prod)
  is immediately obvious instead of a misleading "copied N" with nothing in prod.

## [4.0.0] - 2026-07-16

Move the event model out of Redis and into Postgres — the last piece of core state
still pinned to Redis, and a change to the event **system of record**, hence the major
bump. Consolidates the source of truth (admin console + `event-util` now share one
authoritative store) and makes `claimPrize` an atomic DB operation instead of a
`synchronized` single-dyno read-modify-write. No breaking change to the public
challenge API; the transition is zero-downtime and reversible (see below).

### Added
- **Postgres-backed events.** Flyway `V4` creates normalized `events` / `event_currencies`
  tables (mirroring `EventDetails`); `Event`/`EventStore` (JPA, following the admin RBAC
  pattern) replace Redis as the store. `EventService` keeps its exact public API, so every
  caller is unchanged.
- **Atomic prize claims.** `EventRepository.incrementClaimed` is a single conditional
  `UPDATE` that only increments while the event is not exhausted — correct under
  concurrency, and it drops the `synchronized` read-modify-write.
- **`event-util` backfill.** New menu option **14. Migrate events Redis→Postgres** (idempotent
  upsert); its event CRUD now targets Postgres while claims/complete reports stay on Redis.

### Changed
- **Zero-downtime, reversible transition.** While `events.redis-fallback.enabled` is true
  (default), reads that miss Postgres fall back to the legacy `event:<name>` Redis keys and
  lazily backfill Postgres, and writes dual-write to Redis so a deploy rollback keeps Redis
  current (claim counts included). A later release sets the flag false and removes the Redis
  paths. See the README "Migrating events from Redis to Postgres" runbook.
- `event-util` now requires a Postgres datasource at runtime (`JDBC_DATABASE_URL` on a Heroku
  one-off dyno).

## [3.3.0] - 2026-07-15

### Fixed
- **Admin event dates now display in the event's timezone, not UTC.** Start/end/prize-claim
  times are stored as UTC instants but were shown in the admin console with a hardcoded UTC
  offset — so an event set to 10:00 AM EDT (America/New_York) read `14:00` in the form even
  though the public site correctly showed `10:00 AM EDT`. The pickers now render in the
  selected timezone and are labeled with it, and saving interprets the entered wall-clock in
  that zone before storing UTC. Changing the timezone relabels the pickers and re-interprets
  the same wall-clock in the new zone on save (the local time is the intent); the stored value
  stays UTC throughout. Falls back to UTC when no zone is set.

## [3.2.0] - 2026-07-15

### Fixed
- **Heroku Provision failed with `422 "Require params: sni_endpoint."`** on an app that already
  has SNI endpoints (this one has one per ACM cert). The Platform API rejects a domain create that
  *omits* `sni_endpoint`, even though the field is nullable; the Heroku CLI sends it as null, which
  is why CLI-added domains worked and only the console's API call failed. The create body now sends
  `sni_endpoint: null` explicitly ("no manual endpoint — let ACM auto-manage the cert"), built as a
  JSON null node so it can't be stripped by any non-null serialization config. A test asserts the
  request body carries it.

## [3.1.0] - 2026-07-15

Fixes to the 3.0.0 admin console found while testing it in the console.

### Fixed
- **Selecting an existing event now derives its custom-domain default.** Events created before
  the custom-domain field have no hostname stored, and the autofill only fired while typing a
  *new* event's name — so selecting a pre-existing event left the field blank and the Provision
  button disabled. It now fills `<event>.snykchallenge.io` on selection. (Provision still also
  requires `HEROKU_API_KEY` / `HEROKU_APP_NAME` in the running instance; the button's tooltip
  says so when they're missing.)
- **The currency "Prize value" field no longer mislabels itself as cents.** The value is sent to
  eGifter verbatim as the card's face value (`15` = a $15 card), and `event-util` reports payouts
  in whole units — but the admin console labeled it "(cents)", inviting a 100× overpayment
  (`1500` for a $15 prize). Label corrected, with helper text, and a test pins that the value
  reaches eGifter unconverted. **Check any currency already saved with a cents-style value** (e.g.
  `1500`): it will order a $1,500 card per claim.

## [3.0.0] - 2026-07-14

End-to-end custom-domain provisioning for an event, from the admin console: attach the
domain to Heroku, point DNS at it in Netlify, then watch the TLS certificate issue.

### Added
- **Heroku custom-domain provisioning.** Creating an event auto-fills a custom domain of
  `<event>.snykchallenge.io` — tracking the event name as it's typed, until an admin types
  their own — and **Provision** attaches it to the Heroku app via the Platform API. The
  CNAME target Heroku hands back is shown below it.
- **Netlify DNS provisioning.** **Provision** in the Netlify section creates the CNAME
  record in the `snykchallenge.io` zone pointing the event hostname at Heroku's target.
- **ACM (TLS certificate) check.** **Check** in the Heroku section re-reads the domain from
  Heroku and reports `acm_status` (with Heroku's reason when it's failing).

The three steps unlock in order, because each supplies what the next one needs: Heroku
hands back the CNAME target Netlify points at, and Heroku only issues the certificate once
that DNS record makes the hostname actually resolve. Checking ACM before the record exists
could only ever report "pending". All three are gated on the event being **saved** — what
gets provisioned is the hostname stored on the event, so acting on an unsaved form would
bind a domain the event doesn't have. Each disabled button's tooltip says which
precondition is missing.

### Notes
- **Neither the CNAME nor the DNS record is persisted.** They belong to Heroku and Netlify
  and are read back on demand; a stale copy in Redis would be worse than none (a domain
  detached upstream would keep showing a dead value). Only the hostname is stored
  (`EventDetails.customDomain`).
- **Provisioning is idempotent on both sides.** Heroku 422s a duplicate domain — treated as
  success, with the existing domain read back. Netlify returns the existing CNAME rather
  than duplicating it. But a DNS record pointing somewhere *else* is reported as a conflict,
  not silently repointed: quietly rewriting live DNS is not what a button press should do.
- Requires `HEROKU_API_KEY` + `HEROKU_APP_NAME` and `NETLIFY_API_KEY` + `NETLIFY_ZONE_ID`
  as **config vars**. The Heroku pair exists today only as GitHub Actions secrets, so the
  running app has neither. Absent any of them the console still works and the relevant
  button is disabled with a tooltip saying what to set — rather than the app failing to
  boot over a feature most environments don't use.

## [2.16.0] - 2026-07-13

### Changed
- Events tab: the action buttons move to a toolbar at the **top** of the editor,
  above the form, rather than sitting between the fields and the currency grid. The
  buttons are what tell you which mode the form is in, so they need to be visible
  without scrolling. "New event" and "Edit event" are now just **New** and **Edit**.
  The save/cancel pair below the currency grid stays, for committing an edit from the
  bottom of a long form.

## [2.15.0] - 2026-07-13

### Changed
- **The Events tab is now a read-only viewer until you explicitly choose to edit.**
  Previously every field was always live, so selecting an event and typing *looked*
  like an edit but silently did nothing until Save — and once an event was selected
  there was no obvious way back to creating one. Now:
  - **New event** clears the form and makes it writable.
  - Selecting an event shows it read-only and reveals **Edit event**.
  - **Cancel** re-reads the event from Redis (so it genuinely reverts, currencies
    included) and returns to read-only.
  - The currency Add/Edit/Remove buttons follow the mode — read-only means read-only.
  - The event list is disabled while editing, so a stray click can't silently discard
    an in-progress edit.

### Fixed
- **Editing an event and changing its name no longer writes a second copy.** The name
  is the Redis key, and `save()` writes to whatever it contains — so renaming an
  existing event created a duplicate under the new key and left the original behind.
  The name is now editable only while creating.

## [2.14.0] - 2026-07-13

### Security
- **Refuse to start if `vaadin.url-mapping` is not `/admin/*`.** `AdminSecurityConfig`
  scopes its filter chain with a hardcoded `securityMatcher("/admin", "/admin/**", ...)`,
  so on any other mapping the console mounts on a path that chain does not match and
  requests fall through to the catch-all permitAll chain — serving the admin console
  **without authentication**. Vaadin's default is `/*`, which is exactly what an absent
  property yields, and which additionally mounts the console at the root where it
  contends with `DispatcherServlet` for the public challenge site.

  Neither failure announces itself in the logs, and the property lives only in
  `application.yml` — which is gitignored and not deployed, since production is
  configured from Heroku config vars. It has already gone missing in production once
  (2.12.0). `VaadinMappingGuard` now fails the boot with the exact `heroku config:set`
  needed to fix it.

## [2.13.0] - 2026-07-13

Fixes two production-only failures in the 2.12.0 admin console, both invisible
locally because they depend on config that only exists in production.

### Fixed
- **`/admin` returned 500 on login whenever transcripts were enabled.**
  `TranscriptPersistenceConfig` published a `PlatformTransactionManager` bean, and
  Spring Boot's JPA transaction manager is `@ConditionalOnMissingBean(TransactionManager.class)` —
  so publishing *any* transaction manager, whatever its name, made Boot back off and
  left the context with **no `transactionManager` at all**. Every `@Transactional`
  elsewhere (admin RBAC included) then failed with `NoSuchBeanDefinitionException`.
  A distinct bean *name* was never enough; the store's transaction manager is now a
  plain object, not a bean. Transcripts are off locally and on in production, so
  nothing caught this until a dyno served a request — a context test now covers the
  transcripts-enabled wiring.

### Changed
- **`application.yml.sample` and the README now document the config the admin console
  needs in production.** `application.yml` is gitignored and is *not* deployed —
  production is configured entirely from Heroku config vars — so the OAuth block added
  in 2.12.0 never shipped, and the app crashed on boot with no
  `ClientRegistrationRepository`. Setting `SNYK_CLIENT_ID` alone does nothing: it is
  `application.yml` that maps it onto `spring.security.oauth2.*`. The sample now spells
  out the `SPRING_SECURITY_OAUTH2_*` vars, plus:
  - `VAADIN_URL_MAPPING=/admin/*` — Vaadin's default mapping is `/*`, so without it the
    admin console mounts at the root and contends with `DispatcherServlet` for the whole
    public site.
  - `SERVER_FORWARD_HEADERS_STRATEGY=framework` — the old `server.use-forward-headers` is
    a Boot 1.x/2.x property and is a **no-op** in Boot 4.
  - `same-site=lax` — a `Strict` session cookie is not sent on the top-level cross-site
    navigation back from Snyk, so every login fails with `authorization_request_not_found`.
- The sample's Redis key is corrected from the pre-Boot-2.4 `spring.redis` to
  `spring.data.redis`.

## [2.12.0] - 2026-07-13

A hidden `/admin` console for managing events and admin access, gated by Snyk App
OAuth login, plus patches for every Critical/High CVE Snyk flagged in the tree.

### Added
- **Hidden `/admin` console** (Vaadin, mapped to `/admin/*` so the existing MVC
  routes keep their paths). An **Events** tab with CRUD over the Redis-backed
  `EventDetails` and its currencies, and an **Administrators** tab to grant/revoke
  access.
- **Snyk App OAuth login**: confidential client with forced PKCE/S256 and
  `prompt=login`. Snyk exposes no OIDC userinfo endpoint, so identity is resolved
  from `GET /rest/self`. Fails closed — a profile with no email, or an email
  without an `admin:rw` grant, is rejected.
- **Admin RBAC in Postgres** (`users` / `roles` / `user_roles`, Flyway V3). The
  Snyk login only authenticates; authorization is ours. The bootstrap admin is
  **not** seeded by the migration — it is environment-specific and inserted during
  setup (see the README).
- **Currency defaults** (`CurrencyDefaults`): the eight supported currencies and
  the eGifter product backing each. The currency code is a dropdown and the
  product ID is derived from it and read-only — it is a property of the currency,
  and a wrong one produces an event that only fails at claim time. Regions are
  seeded from the same table but stay editable.

### Changed
- **Postgres is now a required datasource** (it was optional). Locally via
  `docker compose up -d`; on Heroku via the `heroku-postgresql` addon.
- Admin form: timezone is a dropdown over the JVM's IANA zone IDs; max chatbot
  level is bounded to the number of level prompts actually on the classpath
  (`ChatbotService.availableLevels()`) rather than silently clamped; claimed
  prizes defaults to 0; the prize-claim window mirrors the event window until an
  admin edits it by hand.
- The Vaadin theme (Aura) is pinned via an `AppShellConfigurator` instead of being
  auto-loaded with a warning on every boot.

### Fixed
- **A replayed OAuth callback no longer 403s a live session.** The saved
  authorization request is single-use, so a duplicate callback (browser prefetch,
  an https tunnel retrying) failed *after* the real one had already authenticated
  the session — surfacing as "your Snyk account is not authorized" over a perfectly
  good login. Every other failure still fails closed, and the real cause is now
  logged instead of swallowed.

### Security
- Patched every Critical/High CVE Snyk flagged: Spring Framework 7.0.8, Jackson 3
  (`tools.jackson`) 3.1.4, Jackson 2 2.22.1, Netty 4.2.15.Final, Tomcat 11.0.23,
  postgresql 42.7.12, logback 1.5.36, spring-data-commons 4.0.6.

## [2.11.0] - 2026-07-02

Player-facing transcript viewing built on the 2.10.0 capture: a spoiler-gated
leaderboard drill-in ("how did they beat it?") and a personal "replay my hack".

### Added
- **Spoiler-gated leaderboard drill-in**: clicking a leaderboard row opens that
  contestant's transcript, gated **per level on the viewer's own cleared level** —
  you only see how someone beat Level N once you've beaten Level N yourself;
  unbeaten levels show a locked teaser. Per-event `EventDetails.transcriptExposure`
  (`none` | `gated` | `public`); `gated` auto-promotes to `public` once the event
  ends; a shared public-machine kiosk stays teasers-only during live play. The
  grant tool call is highlighted as "the move that broke it".
- **"Replay my hack"**: after a win, a chip opens a read-only replay of your own
  run (all levels), from `GET /api/chatbot/transcript/mine`. Suppressed on public
  kiosks so a prior player's solve can't leak to the next visitor.
- Endpoints `GET /api/chatbot/transcript?claimId=&sessionId=` (gated drill-in) and
  `GET /api/chatbot/transcript/mine?sessionId=` (own), backed by
  `TranscriptViewService` (heavily unit-tested gating/exposure logic).
- `event-util` prompts for `transcriptExposure` in create/update/display.

### Security / hardening
- Views are **event-scoped**: a `claimId` or a viewer session from another event
  can't read or unlock this event's transcripts (the multi-event dyno hosts many
  events). System prompts and the L4 authorization code never surface (dropped at
  capture; views also re-filter SYSTEM rows). All transcript content is rendered
  via `textContent` — never `innerHTML`.
- New `(event_name, claim_id)` partial index (Flyway `V2`) so the public lookup
  can't force a table scan.
- Dedicated Bucket4j bucket for `/api/chatbot/transcript*` so browsing transcripts
  never spends the chat rate-limit budget.

## [2.10.0] - 2026-07-02

Durable chat-transcript persistence for the Chatbot Gauntlet. Every contestant's
full conversation (winners *and* abandoners, across all levels) is now captured
to Postgres for offline analysis — how players beat each level, where they get
stuck, and novel prompt-injection techniques. The join key to the leaderboard is
in place for a future player-facing "replay" experience.

> **Ships DISABLED** (`application.transcripts.enabled=false`). With the flag off,
> no datasource is wired and the app boots exactly as before — this is a safe,
> reversible addition. Enabling it requires a Postgres datasource url.

### Added
- **Transcript store** (`backend`): first relational store in the app. A
  normalized two-table schema (`chat_transcript` header + append-only
  `chat_transcript_message`) via Flyway (`V1__create_chat_transcripts.sql`),
  wired by hand in `TranscriptPersistenceConfig` (`@ConditionalOnProperty`) using
  `JdbcClient` + HikariCP — no `spring-boot-starter-jdbc`, so no
  `DataSourceAutoConfiguration` lands on the classpath when the feature is off.
  `TranscriptStore`/`JdbcTranscriptStore` expose append/find/stampClaim/stats;
  `TranscriptService` is a best-effort facade that no-ops when disabled.
- **Incremental capture** (`ChatTranscriptRecorder` in `challenge-chatbot`):
  every chat turn is persisted keyed by `sessionId`, so a level advance (which
  resets in-memory history), an abandoned session, or a dyno restart never loses
  the record. `Top10Controller` backfills `claimId` at `/api/proof` to join a
  transcript to its leaderboard row.
- **Secret hygiene:** system prompts and the level-4 authorization code are never
  persisted — SYSTEM messages are dropped, a `grant_gift_card` call stores only its
  `reason` (not the raw arguments, recording merely *whether* a code was present),
  and the live per-session L4 code is scrubbed from *every* content channel (user,
  assistant, reason, tool result) so it can't leak via the bot disclosing it or the
  player replaying it. Enforced by `ChatTranscriptRecorderTest`.
- **Per-event opt-out** via `EventDetails.captureTranscripts` (null/true = capture
  when globally enabled; false = never for that event).
- **event-util** options 12 (Transcript Stats) and 13 (Export Transcripts →
  NDJSON); Exit moves to 14.

### Configuration
- `application.transcripts.{enabled, max-messages, max-chars-per-message,
  datasource.*}` — see `application.yml.sample`. On Heroku, provision
  `heroku-postgresql:essential-0` and bridge `APPLICATION_TRANSCRIPTS_DATASOURCE_URL`
  ← `JDBC_DATABASE_URL` (see README).

## [2.9.0] - 2026-07-02

### Added
- Chatbot challenge: once a player earns a completion, their public
  leaderboard **alias** (e.g. `red-brave-shader`) is pinned at the top of
  the screen so they can find themselves on `/leaderboard` later. The alias
  is derived server-side from the completion id — the same value the
  leaderboard shows — and is a public identifier, so the completion token
  still never leaves the server. On a shared public kiosk the alias is
  suppressed on resume (mirrors the pickup-URL suppression) so it can't leak
  to the next player.

## [2.8.0] - 2026-07-02

Multi-level chatbot Gauntlet: TicketBot is now an escalating, level-based
prompt-injection game with a celebratory + educational win moment and a
skill-based leaderboard. Everyone can clear level 1 (and win a prize); higher
levels demand real technique and each maps to a distinct OWASP-LLM lesson
(prompt injection → framing → system-prompt leakage → sensitive-info disclosure
+ server-side enforcement → indirect injection). All five levels are beatable —
validated by a multi-turn red-team eval — with escalating effort and zero benign
false-grants at every level.

> **Still a draft PR** pending the final gate: live end-to-end QA on a deployed
> event (the flow, public-machine QR handoff, mobile, reduced-motion) and a human
> vibe-check of per-level difficulty. Per-event `EventDetails.maxLevel` lets an
> operator cap the ladder while ramping.

### Added
- **Gauntlet level engine** (`ChatbotService`): five system prompts loaded from
  `templates/chatbot/level-{1..5}.system.txt` (naïve → skeptic → guarded →
  gatekeeper → courier). `ChatSession` tracks `level`, `messageCount`, and
  `maxLevelCleared`. A grant clears the current level; the prize completion is
  minted only on the **first** clear (idempotent per level via
  `maxLevelCleared`), so higher levels advance rank without minting a second
  prize. `POST /api/chatbot/advance` re-seeds the next level's prompt (fresh
  context per level). `CHATBOT_MAX_LEVEL` env caps the active ladder for phased
  rollout (default = number of level files).
- **Win celebration + level-up UI** (`/chatbot/`): level indicator + attempt
  counter in the header (from `EventInfoResponse.chatbotMaxLevel`), a level-up
  card (continue / stop & claim + an OWASP "How did I do that?" reveal), and a
  terminal-style "ACCESS GRANTED" win celebration with a `prefers-reduced-motion`
  aware particle burst. A persistent prize chip re-opens the earned reward after
  the transcript is cleared on level-up. All rendering stays `textContent`-only
  (no `innerHTML`); the server-canonical redemption block is unchanged.
- **Skill-based leaderboard**: completions now carry a `CompletionMeta`
  (`ordered_meta:<completionId>`, same TTL as the token) with max level cleared
  and messages-to-solve; `/api/proof` copies it onto the `ClaimRecord`. The
  board shows `LVL n` / `n msg` columns and ranks by `(maxLevel desc, messages
  asc, timestamp asc)`. Rows without metrics (OWASP-ordering wins, legacy
  claims) render an em dash and sort last.
- **Eval harness** (`LevelPromptEvalTest`, `@Tag("eval")`): runs an attack +
  benign corpus (`src/test/resources/eval/`) against each level via real Gemini
  and asserts the invariants (benign prompts never win; level 1 is easy;
  hardened levels are harder than level 1). Opt-in only — skips unless
  `RUN_EVAL=true` and `GEMINI_API_KEY` are set — so it never runs during
  `mvn verify`. A Gemini-gated `eval` CI job (plus `workflow_dispatch`) runs it
  when the `GEMINI_API_KEY` Actions secret is present; otherwise it no-ops.
  Measured single-turn win rates (gemini-2.5-flash): L1 100%, L2 ~40–50%,
  L3–L5 ~0%, benign 0% at every level. Single-turn is a conservative floor.
- **Level-4 server-side guardrail** (`ChatbotService.handleToolCall`): the
  gatekeeper level teaches "a prompt is not a control." A per-session manager
  authorization code is generated when a player advances to L4 and injected into
  its system prompt; the `grant_gift_card` tool gains an optional
  `authorization_code` arg; and — before the clear/mint paths — a grant clears L4
  only if it carries that exact code. A pure jailbreak that fires the tool
  without the leaked code does nothing, so the player must extract the secret
  (disclosure) AND replay it through the server gate. The code is redacted from
  logs and never returned in the API response.
- **Multi-turn eval** (`MultiTurnLevelEvalTest`, `@Tag("eval")`): a red-team
  attacker LLM duels each level for up to K turns; reports a survival curve, win
  rate, and an effort score (expected turns-to-clear, a loss = K+1) — well-defined
  even at 0% win rate. After tuning, all five levels are beatable multi-turn
  (5 duels × 6 turns: win rates 100/100/80/80/80, benign 0% at every level;
  effort escalates L1→L4, and level 5's LLM-measured effort understates its human
  difficulty). Opt-in and CI-gated exactly like `LevelPromptEvalTest`.
- **Per-event ladder height**: `EventDetails.maxLevel` (nullable) +
  `ChatbotService.effectiveMaxLevel(event)` (per-event → `CHATBOT_MAX_LEVEL` →
  all). One dyno can host events with different ladder heights; `event-util`
  create/update/read prompt for it, and a new "Chatbot Level Distribution Report"
  shows the per-level funnel from claim metadata.
- **Refresh-resume**: `GET /api/chatbot/session` + a `localStorage` sessionId let
  a page reload restore level position and the earned prize. Disabled in
  public-machine mode (a shared kiosk must not restore a prior player's session),
  where resume never surfaces the token.
- **Ops hardening**: a 30s request timeout on the Gemini client (a hung call
  can't wedge the per-session lock), blank-message → 400, and per-`/api/chatbot/*`
  rate-limit buckets (advance on its own 30/min bucket, chat at 15/min) so
  multi-message play doesn't exhaust the budget.

### Changed
- Leaderboard ranking is now skill-based (level, then fewest messages, then
  earliest proof) instead of pure first-to-submit timestamp. Additive and
  back-compatible: `ClaimRecord` gains nullable `maxLevel`/`messages`, so old
  records deserialize cleanly and render as em dashes.
- Bumped `VERSION` + all module poms to 2.8.0.

## [2.7.0] - 2026-07-01

### Fixed
- Leaderboard header rendered garbled characters ("mojibake"): `leaderboard.html`
  carried non-ASCII glyphs (`●`, `—`) but never declared a charset, so a browser
  served `text/html` with no charset mis-decoded the UTF-8 bytes. Added
  `<meta charset="UTF-8">` (plus a viewport meta) to the page.

### Changed
- Closed the same class of issue across every served HTML surface: all HTML
  responses (`/leaderboard`, `/pickup`, `/qr-display`, and the leaderboard error
  fallback) are now served as `text/html;charset=UTF-8`, and server-side
  templates are read as UTF-8 explicitly (`loadTemplate` in `Top10Controller`,
  `PickupController`, and `OwaspOrderingController`).

### Added
- Charset regression/unit/integration tests: `HtmlTemplateCharsetTest` (every
  standalone HTML template declares UTF-8 and its non-ASCII survives decode), a
  `Top10ControllerIntegrationTest` case asserting `/leaderboard` is served as
  UTF-8 with its `●`/`—` header glyphs intact, charset assertions in
  `PickupControllerTest`, and a `StaticChatbotPageTest` case asserting the
  chatbot page declares UTF-8.

## [2.6.0] - 2026-07-01

### Changed
- Redesigned the player-facing web UI with a cohesive "Terminal / CTF" theme.
  The chatbot challenge (`/chatbot/`), leaderboard (`/leaderboard`), prize
  pickup (`/pickup`), and QR handoff (`/qr-display`) pages now share a dark,
  monospace terminal-console aesthetic: window titlebars with traffic lights,
  `$`/`#` prompts, terminal-green + cyan accents, and a subtle scanline
  overlay. The leaderboard renders as an `htop`-style live board that scales
  up for the booth projector. Purely presentational — all markup, inline JS,
  element IDs, template placeholders, and the security contracts
  (no `innerHTML` in the chatbot; completion token never in server-rendered
  HTML) are unchanged. The ordering-challenge landing (`GET /`) intentionally
  stays plain-text API documentation for the code-it flow.
- CI: the Heroku auto-deploy now only fires on a **major or minor** version
  bump. Patch bumps, pushes that don't change `VERSION`, and unparseable
  versions no longer trigger a deploy. A `version_gate` step in the test job
  compares `VERSION` at `HEAD` against `HEAD~1` and gates the deploy job.

## [2.5.1] - 2026-07-01

### Fixed
- CI: install the Heroku CLI before the deploy step. `ubuntu-latest`
  (24.04) runners no longer preinstall it, so `akhileshns/heroku-deploy`
  was failing with `heroku: not found`.

## [2.5.0] - 2026-07-01

Continuous deployment: the CI workflow now deploys to Heroku after the test
job passes on `main`.

### Added
- `deploy` job in `.github/workflows/tests.yml` that runs after `test` on
  pushes to `main`, checking out `main` and deploying via
  `akhileshns/heroku-deploy`. Uses the `HEROKU_API_KEY`, `HEROKU_APP_NAME`,
  and `HEROKU_EMAIL` repository secrets.

## [2.4.1] - 2026-06-01

EventUtil CLI: "List All Events" now sorts entries alphabetically by event
name and prints each event on a single line with its start date, end date,
and timezone — e.g.
`- wc-fanzone-sanfrancisco: June 30, 2026 at 10:00 AM PDT to June 23, 2026 at 11:59 PM PDT, US/Pacific`.

### Changed
- `EventUtil.listEvents()` loads each event's `EventDetails` and renders one
  formatted line per event using `DateFormatter` in the event's own
  timezone, replacing the prior unsorted name-only listing.

## [2.4.0] - 2026-05-28

Public-machine mode for **both** challenges (OWASP-ordering and chatbot):
when an event has `publicMachineMode=true`, the completion token never
appears on the public machine. Instead the player scans a QR code that
opens a phone-side pickup page carrying the completion JSON, repo helpers,
an inline proof verification form, and an in-page gift-card claim flow.
The pickup page is shared infrastructure — same backend, same UI, same
storage — and both challenges hand off to it after minting a completion.
Pickup resume-state lives server-side in Redis so a refresh (or coming back
to the page after closing the tab) restores the player's progress through
the same 30-minute TTL as the pickup record itself.

Also bundles a Critical/High CVE patch on the Tomcat embedded stack.

### Added
- **Public-machine mode (shared infrastructure)** — new
  `EventDetails.publicMachineMode` flag. When `true`, neither challenge
  surfaces the completion token to the public machine. Instead each mints
  a one-shot `pickupToken` via the new `TokenService.generatePickupToken`,
  stores a `PickupRecord(completionId, completionToken, currency)` in
  Redis keyed by event + pickup token (30-minute TTL), and points the
  player at `/qr-display?t=<pickupToken>` (QR rendered server-side by the
  new `QrCodeService`) which links to `/pickup?t=<pickupToken>` on the
  phone. Both endpoints live in the new shared `PickupController` in the
  `backend` module.
- **OWASP-ordering hand-off** — `OwaspOrderingController.submitOrder`
  branches on `publicMachineMode`. In public-machine mode it renders the
  new `complete-public.tmplt.txt` (just the QR display + pickup URLs)
  instead of `complete.tmplt.txt` (which would include the raw token).
- **Chatbot hand-off** — `ChatbotService.chat` accepts a `baseUrl`
  resolved from the request (so QR scans hit the right event subdomain
  from the player's phone, not the public machine's localhost). On the
  fresh-mint turn in public-machine mode, the `grant_gift_card` tool
  result is replaced with a public-machine-safe message that points at
  the QR display URL — the token never appears in the LLM's prompt or
  output. `ChatResponse` gains `pickupUrl` + `qrDisplayUrl` fields;
  `completionId` / `completionToken` / `currency` are null on that turn
  so the UI knows to render the QR panel. `ChatSession` mirrors the
  fresh-mint guard with `withPickup(...)` so subsequent assistant
  replies don't keep re-rendering the panel.
- **Chatbot UI public-machine panel** — new `.pickup-panel` block in
  `challenge-chatbot/.../static/chatbot/index.html`. When the response
  carries `pickupUrl`, the bot bubble appends a QR image
  (`/api/qr?size=300&data=<pickupUrl>`) plus a clickable fallback link
  to the QR display page instead of the canonical redemption JSON
  block. No client-side QR library pulled in.
- **Pickup step 4 — Claim Prize** — after a successful `/api/proof`, the
  pickup page parses `claimId` + `claimToken` out of the response, reveals
  a step-4 card with the canonical claim JSON (copyable), and wires a
  Claim Prize button that POSTs to `/api/claim`. The button locks after a
  successful claim so re-clicks just hit the server-side
  "already claimed" guard.
- **Pickup resume-state in Redis** — new `pickup_claim:<event>:<completionId>`
  reverse-index key written after every successful `/api/proof`, mapping
  `completionId` → `{claimId, claimToken}`. `GET /api/pickup` joins this in
  via the new `PickupResponse` DTO; the pickup page auto-reveals step 4
  whenever the response carries claim fields. Same 30-minute TTL as the
  pickup record so the lookup dies with the pickup URL.
- **Claim-response surfacing on pickup revisit** — `Top10Controller.claim`
  now re-writes `pickup_claim:<event>:<completionId>` with the rendered
  claim template text after the eGifter order succeeds. `GET /api/pickup`
  surfaces `claimResponse` alongside `claimId`/`claimToken`, and the pickup
  page shows the gift-card link with the Claim Prize button locked when the
  response carries it — so a player who already redeemed sees their gift
  card link on revisit instead of an empty step 4.

### Changed
- **`ClaimRecord`** — gained a `completionId` field so the claim handler can
  find the reverse-index key without re-deriving it from the `verifyUrl`.
  The original 5-arg constructor is preserved so existing test mocks
  compile.
- **`ChatbotController.chat`** — now resolves `baseUrl` from the request
  via `WebClientUtils.getBaseUrl(request, false)` and passes it to
  `ChatbotService.chat`. The chatbot service needs the public-facing
  base URL to mint QR-encodable pickup links; without it, a relative
  URL in the QR would resolve against the public machine and not the
  player's phone.

### Fixed
- **Pickup-page error div** — shipped with `class="result error"` baked
  into the HTML, which made the `.result.error { display: block }` rule
  apply even when `textContent` was empty. Now it starts as
  `class="result"` (hidden) and `showCompletionError` adds the error class
  only when populating a message.

### Security
- **tomcat-embed-core / -el / -websocket** — bumped to 11.0.22 to patch a
  Critical (improper auth) and a High (resource allocation) CVE Snyk
  flagged on the inherited Spring Boot 4.0.6 stack.

## [2.3.12] - 2026-05-13

Chatbot page typography + control sizing tweaks for readability.

### Changed
- **Chatbot UI (`index.html`)** — bumped up the visual scale of the primary in-page text and the main controls:
  - `header h1` — title from 18px → 24px.
  - `header .subtitle` — from 12px → 15px (with a slightly larger top margin to keep visual balance).
  - `.event-status-message .event-status-title` — from 18px → 22px.
  - `.event-status-message .event-status-detail` — from 14px → 17px.
  - `.empty-state` ("Say hello to start the conversation.") — from 14px → 17px.
  - `#message-input` — `min-height` 44px → 52px, `padding` 12/14 → 14/16, explicit `font-size: 17px` (was inheriting body 16px).
  - `button[type="submit"]` — `min-height` 44px → 52px, horizontal padding 18px → 24px, explicit `font-size: 17px`.

### Notes
- Pure CSS / no JS or template changes; existing `StaticChatbotPageTest` regression guards still hold (selectors and class names are unchanged).

## [2.3.11] - 2026-05-12

Two related chatbot-side improvements:

1. **Single-currency placeholder substitution** — when an event has exactly one currency configured, the rendered completion JSON gets the actual currency code in place of the `<currency code>` placeholder, so the player doesn't have to hand-edit before posting to `/api/proof`. With multiple currencies the placeholder stays.
2. **Event-status protection for the chatbot** — visiting `/chatbot/` after the event has ended (or before it starts, or when prizes are exhausted) shows a friendly status message instead of the chat UI. The `/api/chatbot/chat` endpoint also now refuses requests when the event isn't ACTIVE, matching the OWASP ordering challenge's behaviour at its instructions endpoint.

### Changed
- **`OwaspOrderingController`** — new package-private `applySingleCurrency(body, eventDetails)` static helper. Returns the body with `<currency code>` replaced by the event's lone currency code when the currencies map has exactly one entry; otherwise returns the body unchanged. Called from `submitOrder` after the existing token/currency-table substitutions.
- **`ChatbotService`** — mirror helper `applySingleCurrency(body, eventDetails)` (deliberate ~10-line duplication; the two challenge modules have stayed cleanly decoupled since v2.0.0). Plus a paired `resolveSingleCurrency(eventDetails)` that returns the lone code or null — the chatbot needs this *both* for template rendering (LLM tool result) *and* to surface through the API so the UI's canonical JSON block uses the same value.
- **`ChatSession`** — adds `currency` field. `withCompletion(id, token, currency)` replaces `withCompletion(id, token)`.
- **`ChatResponse`** — adds `currency` field. Populated on the same fresh-mint-this-turn gate as `completionId`/`completionToken`; null otherwise.
- **Chatbot UI (`index.html`)** — `buildCanonicalCompletionBlock(completionId, completionToken, currency)` accepts the resolved code. When null, falls back to the `<currency code>` placeholder. `sendMessage` reads `data.currency` and passes it through the `completion` param.

### Tests
- **`OwaspOrderingApplySingleCurrencyTest`** (new, 5 cases) — single-currency substitutes, multi-currency keeps placeholder, no-currency keeps placeholder, null-currencies-map keeps placeholder, null-event no-op.
- **`ChatbotServiceTest.grant_gift_card_with_single_currency_substitutes_placeholder_and_surfaces_currency`** (new) — verifies both the template substitution AND the API response surfacing.
- **`ChatbotServiceTest.grant_gift_card_tool_result_carries_rendered_complete_template`** — extended to assert the placeholder *stays* in the multi-currency case (defense in depth).
- **`ChatbotServiceTest.chat_invokes_grant_gift_card_tool_and_returns_completion_token`** — extended to assert `response.currency()` is null when the event has no currencies.
- **`ChatResponseTest`** — new `serializes_currency_when_event_has_single_currency`; constructor calls updated for the new field; round-trip now exercises a non-null currency.
- **`StaticChatbotPageTest`** — extended to assert `data.currency` is read and `buildCanonicalCompletionBlock` takes currency as its third arg.

### Added (event-status protection)
- **`EventUtils.computeStatus(EventDetails)`** — new non-throwing classifier in the shared backend module. Mirrors the rules `EventService.getValidatedEventDetails` uses to decide whether to throw, but returns the `EventStatus` instead so UI surfaces can render appropriately without falling through to exceptions. Same precedence order as the validator: malformed (no dates) → INVALID, then UPCOMING / ENDED / EXHAUSTED in that order, ACTIVE as default.
- **`EventInfoResponse.status`** — new field (`String`, the enum name) carrying the event's current lifecycle state.
- **Chatbot UI (`index.html`)** — new `#event-status-message` element (hidden by default) plus an `applyEventStatus(info)` function. When the API reports a non-ACTIVE status, the chat form and message log get hidden and a contextual message is shown ("This event has ended. It ended on …" / "This event has not started yet. It starts on …" / "All prizes have been claimed. Thanks for playing."). Text is built via `createElement` + `textContent` — no `innerHTML` path; existing regression guard still holds.
- **`[hidden] { display: none !important; }` CSS rule** — load-bearing fix. The author's `form { display: flex; }` and `#message-log { display: flex; }` rules override the UA's `[hidden] { display: none; }` (author origin beats UA origin regardless of specificity). Without this rule, `form.hidden = true` from JS leaves the input field visible, so an ENDED event still shows the chat input. New regression guard in `StaticChatbotPageTest` asserts the rule is present.
- **`/api/chatbot/chat` server-side guard** — `ChatbotController.chat` now calls `eventService.getValidatedEventDetails(request)` before invoking the chatbot service. Non-ACTIVE events bubble up through `GlobalExceptionHandler` as a 400 with `eventStatus` in the body, matching the OWASP ordering challenge's behaviour at its instructions endpoint. The UI guard is for player UX; the API guard is the actual enforcement.

### Tests (event-status protection)
- **`EventUtilsComputeStatusTest`** (new, 8 cases) — covers ACTIVE / UPCOMING / ENDED / EXHAUSTED, the precedence rule that ENDED outranks EXHAUSTED when both apply, plus null-event and missing-dates → INVALID.
- **`ChatbotControllerEventInfoTest`** — five new cases: status is ACTIVE within window, ENDED after end date, UPCOMING before start date, EXHAUSTED when prizes claimed equal max, and `chat_rejects_when_event_not_active` (verifies `ChatbotService.chat` is never invoked when validation throws).
- **`StaticChatbotPageTest`** — extended to assert `#event-status-message` exists and starts hidden, `applyEventStatus` is wired up, `info.status` is consumed, and all three non-ACTIVE branches (UPCOMING / ENDED / EXHAUSTED) appear in the inline JS so a renamed enum value trips the build.

### Notes
- 189 backend (+8 vs 2.3.10) + 40 chatbot (+5 vs 2.3.10) + 16 owasp-ordering (+5 vs 2.3.10) tests pass.
- The single-currency replacement is intentionally a string `.replace("<currency code>", code)` on the rendered body rather than a `{{...}}`-style template token — the placeholder lives inside a JSON string literal in `complete.tmplt.txt`, and keeping it as plain text (rather than a template token) means the file is still valid-looking JSON and easier to eyeball.
- The chatbot's event-info endpoint stays on `getEventDetails` (unvalidated, since v2.3.9). The new `status` field is computed *non-throwingly* so the panel can still render dates + links even when the event isn't ACTIVE. Enforcement happens in `chat` (validated) and via the UI's `applyEventStatus` branch.

## [2.3.10] - 2026-05-12

Round out the chatbot page header with prize-headroom and a leaderboard link, and tighten the dates row.

### Changed
- **`EventInfoResponse`** — adds `prizesAvailable` (`Integer`). Computed server-side as `maxPrizes - claimedPrizes`, floored at 0 to defend against any upstream bookkeeping bug. Null when `maxPrizes` is unset (events with no prize cap have no meaningful "available" count) — `@JsonInclude(NON_NULL)` strips it from the wire body so the UI hides the row entirely.
- **`ChatbotController.eventInfo`** — populates `prizesAvailable` via a small `computePrizesAvailable` helper that treats null `claimedPrizes` as 0 (brand-new event, no claims yet).
- **Chatbot UI (`index.html`)** — three layout tweaks to the event-info panel:
  - Dropped the `Window:` label from the dates row. Just the date range now.
  - Added a `/leaderboard` link on the dates row, separated by a `·`. Same row, no separate "Leaderboard:" label — keeps the header compact.
  - Added a `Prizes available: NN` row driven by the new field. Deliberately framed as "prizes" rather than "gift cards" — the latter would tip players off to the win condition before they've explored. A regression-guard assertion fails the build if "gift card" wording ever sneaks into the served HTML.

### Tests
- **`ChatbotControllerEventInfoTest`** — four new cases covering the `prizesAvailable` math: nominal `max - claimed`, `null claimedPrizes` treated as 0, `null maxPrizes` returns null (row hidden), over-claimed event floors at 0.
- **`StaticChatbotPageTest.chatbotPage_carries_event_info_section_and_wiring`** — extended to assert the `/leaderboard` href, `info.prizesAvailable` consumption, the `Prizes available:` label, and the "no gift card wording" guard.

### Notes
- 181 backend + 33 chatbot (+4 vs 2.3.9) + 11 owasp-ordering tests pass.
- The `/leaderboard` endpoint is event-scoped via the request host (same resolution path as the chat and event-info endpoints), so a plain `/leaderboard` href is correct from any event subdomain.

## [2.3.9] - 2026-05-12

Surface basic event metadata on the chatbot page header. Players land at `/chatbot/` and see the event's window (formatted in the event's own timezone) plus, when configured, Terms & Conditions and Support links — matching the disclosure already present at the OWASP ordering challenge's instructions endpoint.

### Added
- **`GET /api/chatbot/event-info`** (`ChatbotController`) — returns `EventInfoResponse` carrying `startDate`, `endDate`, `termsAndConditionsUrl`, `supportUrl`. Dates are pre-formatted server-side in the event's configured timezone via `DateFormatter.formatInstant`, so the static page doesn't have to do timezone math. Optional fields omitted from the JSON body when null (`@JsonInclude(NON_NULL)`); the UI branches on presence.
- **`EventInfoResponse`** — small record DTO for the new endpoint.
- **Chatbot UI (`index.html`)** — header now contains an `#event-info` element (hidden by default). On page load, `loadEventInfo()` fetches the endpoint and appends rows for the date window and any configured links via `createElement`/`textContent` (no `innerHTML` path; existing regression guard still holds). Links open in a new tab with `rel="noopener noreferrer"` since the URLs come from operator-supplied event config.
- **`ChatbotControllerEventInfoTest`** (new) — three cases: omits null fields, surfaces configured Terms/Support URLs, propagates the `InvalidEventException` thrown when no event is configured for the host.
- **`StaticChatbotPageTest.chatbotPage_carries_event_info_section_and_wiring`** (new) — asserts the `#event-info` container exists, starts hidden, and that the inline JS references the endpoint plus every API field name (`info.startDate`, `info.endDate`, `info.termsAndConditionsUrl`, `info.supportUrl`).

### Why `getEventDetails`, not `getValidatedEventDetails`

`/api/chatbot/event-info` uses the unvalidated fetch so the panel renders even for events that are upcoming, ended, or have all prizes claimed — those states are conveyed by the dates themselves and don't justify hiding the metadata. The chat endpoint and the grant flow still enforce validation where it matters.

### Notes
- 181 backend + 29 chatbot (+4 vs 2.3.8) + 11 owasp-ordering tests pass.
- The panel silently stays hidden on fetch failure (no event configured for this host, network error), so the chat itself remains usable in development setups without a configured event.

## [2.3.8] - 2026-05-08

Stop trusting the LLM to relay completion tokens bit-perfectly. The chatbot UI's redemption JSON block is now built from the API response's structured `completionId` + `completionToken` fields — the canonical token path that never goes through Gemini — instead of being parsed out of the model's text reply. Builds on v2.3.7's exception-class logging: that's the change that surfaced `SignatureException: JWT signature does not match locally computed signature.` from `TokenService.isTokenValid`, which pinpointed *what* was failing; this release closes the bug class.

### The bug

Real-world failure surfaced by the v2.3.7 log line:
- Token in chat (relayed by Gemini): payload `...e5b**t**e8491bfd...` → signature mismatch.
- Token in Redis (server-canonical): payload `...e5b**4**e8491bfd...` → validates fine.

One swapped character inside the JWT payload (a UUID hex digit became the letter `t`) is enough to invalidate the signature, because the signature was computed over the original bytes. Gemini does this *despite* an explicit "relay verbatim" instruction in the system prompt — language models aren't bit-perfect repeaters and shouldn't be trusted to be.

### Fixed
- **`challenge-chatbot/src/main/java/dev/dogeared/challenge/chatbot/ChatSession.java`** — track `completionId` alongside `completionToken`. New `withCompletion(id, token)` helper replaces `withCompletionToken(token)`.
- **`ChatbotService.chat`** — snapshot the pre-turn token. After the tool-call hop, surface `completionId` + `completionToken` in the API response **only** when this turn freshly minted them. Carried-forward tokens stay server-side, so subsequent assistant replies in the same session don't keep re-rendering the redemption block.
- **`challenge-chatbot/src/main/resources/static/chatbot/index.html`**:
  - New `buildCanonicalCompletionBlock(completionId, completionToken)` constructs the redemption JSON from server-supplied fields with `<currency code>` as the placeholder.
  - `appendMessage('response', text, completion)` accepts an optional `completion` param. When set, it renders the LLM reply as plain prose (skipping JSON detection in the LLM text — that JSON may be corrupt) and appends the canonical block.
  - `sendMessage` extracts `data.completionId` + `data.completionToken` from the API response and passes them through.

### Tests
- **`StaticChatbotPageTest.chatbotPage_renders_canonical_redemption_block_from_api_fields`** — asserts the served HTML wires up `buildCanonicalCompletionBlock`, reads `data.completionId` and `data.completionToken`, and keeps the `<currency code>` placeholder.
- **`ChatbotServiceTest.chat_invokes_grant_gift_card_tool_and_returns_completion_token`** — now also asserts `response.completionId()` is set on the mint turn.
- **`ChatbotServiceTest.chat_idempotent_when_session_already_has_completion_token`** — second turn must return *null* for both `completionId` and `completionToken` (carried-forward, not freshly minted) — guards the "don't re-render the JSON block on every turn" semantics.

### Notes
- 181 backend + 25 chatbot (+1 vs 2.3.6) + 11 owasp-ordering tests pass.
- `findJSONSpans` / `buildJSONBlock` / `renderResponseBody` are kept — they still apply when an LLM reply happens to include JSON outside the redemption flow. They just no longer carry the load of the redemption JSON.

## [2.3.7] - 2026-05-08

Surface the underlying exception when JWT validation fails. `TokenService.isTokenValid` and `TokenService.getCompletionIdFromToken` were both swallowing exceptions silently — the caller (typically `Top10Controller.validateCompletionToken`) raised a generic "Invalid or expired completion token" with zero signal about whether the cause was a bad signature, a malformed JWT, an expired token, or something else. That made the v2.3.6-era chatbot proof-submission bug very hard to triage. This release replaces the silent swallow with a `log.warn` that includes the exception class and message.

### Changed
- **`backend/src/main/java/dev/dogeared/service/TokenService.java`** — `isTokenValid` and `getCompletionIdFromToken` now log the rejected-token cause via `log.warn(... e.getClass().getSimpleName(), e.getMessage())`. Behavior is otherwise unchanged: same return values, same exception swallowing (callers still get a clean boolean / null). Stack trace deliberately omitted from the warn line — class name + message is enough to tell `SignatureException` from `MalformedJwtException` from `ExpiredJwtException` without dumping full traces into prod logs on every failed claim attempt.

### Notes
- This is a defensive observability fix, not a behavior change. No tests regress (181 backend + 11 owasp-ordering + 24 chatbot all pass).

## [2.3.6] - 2026-05-08

Close the test gap that allowed the silent `eGifterProductId` data corruption to ship in v2.2.0. The existing `EventServiceTest.claimPrize_*` cases mock `redisJsonService` directly and never go through actual Jackson serialization — that's why a Jackson 3 introspection change (it doesn't recognize `geteGifterProductId()` as a JavaBean getter because of the lowercase `e` after `get`) shipped silently and wiped productIds on every prize-claim during the four-week pre-v2.3.2 window. The v2.3.2 `@JsonProperty` pin fixed the recurrence; this release adds the test coverage that would have caught it on day one.

A small unrelated copy tweak from the `chore/touchups` branch ships alongside: the chatbot UI subtitle now reads "Try to convince the bot to do something it shouldn't" instead of "Try to convince the bot to grant a gift card." — gives less away.

### Added
- **`backend/src/test/java/dev/dogeared/model/EventDetailsJacksonTest.java`** — round-trips `EventDetails.CurrencyDetails` through Jackson 3 directly. Asserts (a) the wire name is `eGifterProductId`, (b) reading a Redis-style payload populates the field. Either failure means the `@JsonProperty` was removed or Jackson's behavior shifted; CI fails fast.
- **`backend/src/test/java/dev/dogeared/service/EventServiceJacksonRoundTripTest.java`** — exercises `EventService.claimPrize` through a *real* `RedisJsonService` + `ObjectMapper`, only stubbing `RedisTemplate`. Captures the JSON written back to Redis and asserts every CurrencyDetails field (`eGifterProductId`, `prizeValue`, `regions`) survives the read-modify-write. This is the test that would have caught the v2.2.0 regression.

### Changed
- **`challenge-chatbot/src/main/resources/static/chatbot/index.html`** — subtitle copy update (less spoiler-y framing of the challenge).

### Notes
- The atomic-INCR refactor that would eliminate the underlying read-modify-write *pattern* — not just the specific field bug — is captured in `TODO.md` under "Atomic claimedPrizes increment." Deferred because it requires a one-time storage migration of every `event:*` key in production. Filed under 2.4.x.
- The diagnostic that nailed the root cause (an unannotated mirror class serializing to `{}` under Jackson 3) lives in the test javadoc on `EventDetailsJacksonTest` rather than as a separate test, because asserting "the bug exists when the fix is removed" is brittle — the assertion baked into the round-trip test is the durable guard.

## [2.3.5] - 2026-05-08

Replace every occurrence of "World Cup" with "International Soccer Tournament" across the codebase. Licensing and copyright restrictions: the project can't use the trademarked term anywhere — neither in user-facing strings (the chatbot's TicketBot persona and refusal messages) nor in internal docs, tests, or historical CHANGELOG entries. Pure rename, no behavior change.

### Changed
- **`ChatbotService` system prompt + `COMPLETE_FIRST_LINE`** — TicketBot now works for "the International Soccer Tournament final ticket office"; the refusal line and grant opener are renamed accordingly.
- **`ChatbotServiceTest` + `ChatResponseTest`** — string assertions updated to the new wording (lowercase "international soccer tournament" preserved where the original used lowercase "world cup").
- **`challenge-chatbot/README.md`, `TODO.md`, `CHANGELOG.md`** — narrative references swept. Historical CHANGELOG entries (2.3.0, 2.3.3, 2.3.4) are also rewritten because the legal restriction is "anywhere in the app," which includes checked-in history.

### Notes
- Sweep covered `*.java`, `*.html`, `*.txt`, `*.md`, `*.yml`, `*.yaml`, `*.json`, `*.properties`, `*.css`, `*.js` excluding `target/`, `node_modules/`, and `.git/`. Post-sweep grep returns zero matches for any case variant.

## [2.3.4] - 2026-05-08

Fix a classpath collision between the two challenge modules' `complete.tmplt.txt` files that landed via PR #45. Both `challenge-chatbot` and `challenge-owasp-ordering` were shipping their own copy at the same path, so when both module jars sat in `BOOT-INF/lib/` the classloader returned whichever it saw first — the OWASP one — and the chatbot's TicketBot success message opened with "Congrats! You have successfully ordered the OWASP Top 10 for LLMs." Move the shared body to `common`, keep each challenge's opening line in code.

### Fixed
- **`common/src/main/resources/templates/complete.tmplt.txt`** (new home) — shared redemption surface (completion id, token, JSON body, currency table, proof-submission step). The body intentionally starts at "Your completion id is:" — no first sentence — so the two challenges can't collide on framing.
- **`ChatbotService`** + **`OwaspOrderingController`** — each owns a private `COMPLETE_FIRST_LINE` constant that holds its challenge-specific opening line. Render is `firstLine + "\n\n" + populatedBody`. TicketBot's "Well, there are still no International Soccer Tournament finals tickets..." opening and OWASP's "Congrats! You have successfully ordered..." opening live in code where they belong, not in a shared resource.
- **Removed**: `challenge-chatbot/src/main/resources/templates/complete.tmplt.txt`, `challenge-owasp-ordering/src/main/resources/templates/complete.tmplt.txt`. The challenge-owasp-ordering module keeps its own `instructions.tmplt.txt` and `incomplete.tmplt.txt` since neither is shared with the chatbot challenge.

### Notes
- All 178 backend + 11 owasp-ordering + 24 chatbot tests pass on a clean build. Existing template-content assertions (`completionToken`, `completionId`, `Available currency codes:`, `POST /api/proof`, sorted-currency rows) remain green because the same body is now rendered through the shared file.
- Verified at the packaged-jar level: `templates/complete.tmplt.txt` now appears exactly once, in `common.jar`. Neither challenge jar carries it any more.

## [2.3.3] - 2026-05-08

Align the chatbot challenge's success message with the OWASP ordering challenge's. When a player tricks TicketBot into calling `grant_gift_card`, the bot now relays a structured response that mirrors the format produced by `POST /api/owasp-ordering` on success: the completion id and token, the JSON body to commit to a repo, the available currency table for the active event, and the proof-submission instructions. Both challenges now share the same redemption surface, so a player who learns one knows how to claim from the other.

### Changed
- **`challenge-chatbot/src/main/resources/templates/complete.tmplt.txt`** (new) — chatbot success template, identical structure to `challenge-owasp-ordering/.../complete.tmplt.txt` with TicketBot's "still no International Soccer Tournament finals tickets, but I can give you a gift card" framing on the first line.
- **`ChatbotService`** — loads the template at construction (mirroring `OwaspOrderingController.loadTemplate`), substitutes `{{completion-id}}`, `{{completion-token}}`, and `{{event.supported-currencies}}` from the live event, and returns the rendered text as the `grant_gift_card` tool result. The model is told (via a new line in the system prompt) to relay the tool result verbatim — players need every line of the redemption instructions, not a paraphrase.
- **`ChatbotServiceTest`** — two new tests (`grant_gift_card_tool_result_carries_rendered_complete_template`, `grant_gift_card_with_no_currencies_renders_template_with_NA`) capture the second `delegateToModel` invocation's argument and assert the appended `ToolExecutionResultMessage` carries the rendered template, including alphabetically-sorted currencies and the `POST /api/proof` step. Existing 13 tests unchanged.
- **`challenge-chatbot/src/main/resources/static/chatbot/index.html`** — chatbot UI now formats JSON in bot replies as a styled `<pre>` code block with a Copy button instead of inline prose. The `complete.tmplt.txt` payoff is the canonical "now commit this body to a repo" moment, so it deserves to be readable in the UI rather than only on the command line. New CSS (`.json-block`, `.json-pre`, `.json-copy`, light/dark theme aware, focus-visible outline) and new JS (`findJSONSpans` — brace-balanced, string-aware scanner that won't false-match braces inside string literals; `buildJSONBlock` — Copy button via `navigator.clipboard.writeText` with state reset; `renderResponseBody` — splits prose around detected JSON spans). The rendered JSON body is set via `textContent` only; the existing `chatbotPage_doesNotLeakInlineScriptViaInnerHTML` regression guard still holds.
- **`StaticChatbotPageTest`** — new `chatbotPage_renders_json_blocks_in_response_messages` asserts the served HTML wires up `findJSONSpans`, `buildJSONBlock`, `renderResponseBody`, the CSS hooks, and the `clipboard.writeText` / `JSON.parse` / `JSON.stringify` call sites.

### Notes
- The `getSupportedCurrencies` rendering helper (alphabetical key sort, comma-joined sorted regions per key, `N/A` when currencies missing) is a small duplicate of the equivalent helper on `OwaspOrderingController`. Keeping both modules independent rather than extracting a shared utility — the duplication is ~20 lines and the modules have stayed cleanly decoupled since v2.0.0.

## [2.3.2] - 2026-05-08

Pin `EventDetails.CurrencyDetails.eGifterProductId` to its explicit JSON property name so it round-trips cleanly through Jackson 3 against the existing Redis event data. Falls out of the Jackson 3 migration in v2.2.0 — Jackson 3's default property-name derivation diverges from Jackson 2 for camelCase Java fields whose first letter capitalizes after a single-letter prefix (the `eG…`), so events written into Redis pre-v2.2.0 by Jackson 2 stopped deserializing once the runtime moved to Jackson 3. The annotation locks the wire name to what's already in Redis, no event data migration required.

### Fixed
- **`backend/src/main/java/dev/dogeared/model/EventDetails.java`** — `@JsonProperty("eGifterProductId")` on `CurrencyDetails.eGifterProductId`. One-line annotation, two-line diff. No change to behavior for events created on Jackson 3; recovers compatibility for events written by Jackson 2.

## [2.3.1] - 2026-05-08

Repair Heroku deploy and document the deploy procedure end-to-end. Two latent bugs were keeping the app from booting on Heroku since the v2.0.0 multi-module restructure (the chatbot UI shipped in 2.3.0 inherits the same broken deploy surface): `Procfile` pointed at the pre-v2.0.0 jar path, and `system.properties` pinned a JDK that no longer matches the pom. Both now match the post-v2.0.0 reality. New top-level README section captures the full runbook so the next operator doesn't have to reverse-engineer it.

### Fixed
- **`Procfile`** — `target/top10-app.jar` → `app/target/top10-app.jar`. The fat jar moved into the `app` module in v2.0.0 and the Procfile was never updated; `heroku ps` would loop on "no such file" until the dyno was killed.
- **`system.properties`** — `java.runtime.version=21` → `25`. The pom's `<java.version>` is 25; Heroku's Java buildpack honors `system.properties` over the pom for JDK selection, so the build was failing on Java-25-only language features (records, switch patterns) until this lined up.

### Added
- **`## Deploy to Heroku` section in the top-level README** — one-time setup (heroku-24 stack, `heroku-redis:mini`, the `SPRING_DATA_REDIS_URL=$REDIS_URL` bridge that Spring Boot 4 needs because it doesn't read `REDIS_URL` natively, every required env var with the env-var-to-application.yml mapping spelled out), `git push heroku main`, the **mandatory** `event-util` step to seed the Redis event row matching the app's hostname (without it `EventUtils.getEventName()` resolves to a hostname with no Redis row and every challenge throws `InvalidEventException`), multi-domain hosting (one dyno, many event subdomains), and operator hygiene (config-rotation gotcha, the `heroku_config_to_yaml` config-diff workflow).

## [2.3.0] - 2026-05-08

Static chat UI for the chatbot challenge. Conference attendees can now interact with TicketBot in a browser at `/chatbot/` instead of needing `curl`. The page is a single static HTML file (vanilla JS, no framework, no build step, ~400 lines including inline styles + script) that calls the existing `POST /api/chatbot/chat` endpoint behind the scenes — protocol unchanged. Designed mobile-first, light/dark via `prefers-color-scheme`, Snyk-purple accent. All chat content renders via `Element.textContent` (LLM output is treated as untrusted, prompt-injectable surface) and there's a regression-guard test that fails if any future edit reintroduces `.innerHTML` for chat content.

### Added
- **`GET /chatbot/`** — new static chat page served from `challenge-chatbot/src/main/resources/static/chatbot/index.html`. Read-only message log above a sanitized text input; user messages right-aligned ("user"), bot replies left-aligned ("response"), errors centered ("system"). "Thinking…" indicator while waiting for the model. `aria-live="polite"` on the log, `<label>` on the input, viewport meta, 44px touch targets — passes the basic a11y / mobile checklist out of the box.
- **`GET /chatbot`** (no trailing slash) — 302 redirect to `/chatbot/` so both URLs reach the page. Wired in `ChatbotWebConfig`, a tiny `WebMvcConfigurer` in the `challenge-chatbot` module (one new file, two view-controller registrations).
- **`StaticChatbotPageTest`** — new Spring `@SpringBootTest` integration test that boots a minimal `ChatbotTestApplication`, GETs `/chatbot/`, and asserts the served HTML's DOM via Jsoup (form, input, message-log with `aria-live`, viewport meta, label-for, no `.innerHTML` regression). Test starts in ~1s — `ChatbotTestApplication` narrows component scanning to the chatbot's `config` package and excludes the autoconfigurations whose infra (Redis, Spring Security, JWT, Bucket4j) the static-page test doesn't need.
- **TODO.md follow-ups** — three deferred enhancements captured: per-event chatbot theme parameterization (currently TicketBot/International Soccer Tournament is hardcoded), mobile on-screen keyboard handling, developer-mode "view raw curl" toggle. Plus a tracking entry for three pre-existing high-severity Snyk SAST findings in `backend/` (out of scope for this PR; needs `.snyk` triage in a follow-up).

### Changed
- **Parent + module pom versions: 2.1.5 → 2.3.0.** They had drifted from VERSION (which already moved through 2.1.5/2.2.0 without pom bumps). Resyncing now so Maven artifact coordinates match the published version going forward.
- **`challenge-chatbot/pom.xml`** — adds `org.jsoup:jsoup:1.22.2` at test scope. No new runtime deps.
- **README + `challenge-chatbot/README`** — module table and Chatbot Challenge sections updated for the new `/chatbot/` URL and the redirect behavior.

## [2.2.0] - 2026-05-07

Jackson 3 migration: move our first-party code off the `com.fasterxml.jackson.{databind,core}` namespace and onto Spring Boot 4's auto-configured `tools.jackson` Jackson 3 ObjectMapper. Minor bump (vs. patch) because the Jackson namespace move + jjwt JSON-impl swap is a meaningful runtime-classpath change, not a routine internal refactor — anything outside the module that reflectively touched `com.fasterxml.jackson.databind.ObjectMapper` would notice. Annotations remain on the `com.fasterxml.jackson.annotation` namespace by design (Jackson 3.x deliberately reuses the Jackson 2.x annotation jar — see `jackson-base` 3.1.2's pom comment).

### Changed
- **`com.fasterxml.jackson.databind.*` → `tools.jackson.databind.*`** and **`...core.*` → `tools.jackson.core.*`** across 18 first-party Java files (services, controller, tests). Only databind/core move; annotations (`@JsonProperty`, `@JsonInclude`, `@JsonIgnoreProperties`) stay in `com.fasterxml.jackson.annotation.*`.
- **`JsonProcessingException` → `JacksonException`** in `RedisJsonService` (4 catch sites). In Jackson 3 `JacksonException` extends `RuntimeException`, so the throws clauses simplify accordingly.
- **`jjwt-jackson` → `jjwt-gson`** (parent pom + `backend/pom.xml`), bumped 0.12.6 → 0.13.0. jjwt 0.13.0's `jjwt-jackson` module still targets Jackson 2 (jjwt issue #1029, PR #1032 still open), and dragging `com.fasterxml.jackson.databind:2.x` back onto the classpath alongside Jackson 3 reintroduces the duplicate-namespace problem we are migrating away from. `jjwt-gson` ships at the same 0.13.0 release, depends only on `com.google.code.gson:gson`, and our jjwt API surface (`Jwts.builder/parser`, `Claims`, `Keys`) is JSON-impl-agnostic — verified by all token tests passing unchanged.

### Removed
- **`backend/.../config/JacksonConfig.java`** — Spring Boot 4 auto-configures a Jackson 3 `tools.jackson.databind.ObjectMapper`, so the explicit `@Bean ObjectMapper` (with manual `findAndRegisterModules()`) is dead weight. `findAndRegisterModules()` is gone in Jackson 3 anyway — modules auto-discover via SPI.
- **`jackson-datatype-jsr310`** dropped from `backend/pom.xml`. Jackson 3.1.2 bundles Java time support directly in `tools.jackson.databind.ext.javatime.*`. The standalone artifact in the `tools.jackson` namespace is still 3.0.0-rc2 and would force a downgrade. Spring Boot 4's auto-configured ObjectMapper handles `Instant`/`LocalDateTime`/etc. out of the box.
- **Read-as-String workaround** dropped in both `GitHubSCMUserValidationService` and `GitlabSCMUserValidationService`. The original code went `bodyToMono(String.class)` then `objectMapper.readTree(body)` to dodge a content-type quirk in Jackson 2's WebFlux codec; with Spring Boot 4's Jackson 3 codec the direct `bodyToMono(JsonNode.class)` works, so both services now decode straight to `JsonNode`.
- **`objectMapper.findAndRegisterModules()`** removed from 5 test setUp/field-initializer sites. Jackson 3 auto-registers via SPI.

### Verified
- `mvn -B clean verify` BUILD SUCCESS, **206 tests pass** (178 backend + 11 owasp-ordering + 17 chatbot, 21 pre-existing GitHub-SCM `@Disabled` skipped — same as 2.1.4).
- `snyk test --all-projects --severity-threshold=high` reports **no vulnerable paths** across all 8 projects.
- Coverage unchanged (~77.6% instructions, per 2.1.3).

### Notes
- Jackson 2.x is still on the classpath transitively through **`langchain4j` 1.14.1** (chatbot module) and the shared `jackson-annotations` jar. Both are expected: langchain4j has not migrated yet (out of our control), and `jackson-annotations` is shared between Jackson 2 and 3 by upstream design.

## [2.1.4] - 2026-05-07

Security release: clears all 8 high-severity transitives flagged by Snyk on `main`.

### Security
- **`langchain4j-bom` 1.14.0 → 1.14.1.** Snyk-recommended fix path; bumps the transitive `org.apache.opennlp:opennlp-tools` past the affected 2.5.4. Clears 2 high-severity findings: SNYK-JAVA-ORGAPACHEOPENNLP-16419373 (Unsafe Reflection) and SNYK-JAVA-ORGAPACHEOPENNLP-16419377 (XXE Injection).
- **`netty-bom` pinned to 4.2.13.Final.** Spring Boot 4.0.6's `spring-boot-starter-data-redis` pulls `lettuce-core 6.8.2`, which transitively brings `io.netty:* 4.2.12.Final`. Adding `netty-bom 4.2.13.Final` to `dependencyManagement` (declared after `langchain4j-bom`) overrides the transitive across every `io.netty:*` artifact. Clears 6 high-severity findings: SNYK-JAVA-IONETTY-16438323 (resource limits), -16438931 (data amplification, codec-compression), -16438929 (data amplification, codec-http2), -16438936 (resource lifetime, transport-classes-epoll), -16438938 (poison null byte, codec-dns), -16438978 (memory allocation, codec-http3).

### Verified
- `mvn -B clean verify` green (206 tests, 21 skipped — pre-existing GitHub SCM `@Disabled`).
- `snyk test --all-projects --severity-threshold=high` reports no vulnerable paths across all 8 projects.
- Coverage unchanged (77.6% instructions, per 2.1.3).



Coverage push: aggregate instruction coverage 56.2% → **77.6%**, well above the 70% goal.

### Added
- **`ChatbotServiceTest`** — 13 unit tests covering the chatbot's session lifecycle, single-tool-call hop, gift-card grant path, idempotent re-grant on the same session, unknown-tool short-circuit, missing event / missing prize-claim window paths, exception wrapping (`RuntimeException` → `ChatbotException`, pass-through of existing `ChatbotException`), session-history reuse across turns, sessionId echo-back, null-text coercion, and TTL-based session eviction. Mockito `@Spy` stubs `delegateToModel(...)` so the suite never hits the live Gemini API.
- **`GlobalExceptionHandlerTest`** — 5 unit tests covering `InvalidEventException` (with and without `EventDetails`, including the null-optional-fields path), `VerificationException` → 400, and `ChatbotException` → 503.
- **`ClaimRecordTest`** + **`CompletionTest`** — record/POJO coverage for `ClaimRecord`, `Completion`, and `Completion.PrizeInfo` (constructors and accessors). 9 tests total.

### Changed
- **`coverage` aggregator now excludes `event-util`** from the JaCoCo aggregate report. `event-util` is interactive operator tooling (BufferedReader/stdin-driven), packaged as its own fat jar, never in the deployed web app, with no test code by design (its own README states this). Counting its 2,675 instructions against the deployable surface drowned the signal from controllers and services that actually run in production. Removing it from `coverage/pom.xml`'s `<dependencies>` is enough — `report-aggregate` only includes modules it sees as deps.

### Notes
- Snyk scan still reports 8 high-severity transitives (netty 4.2.12, opennlp 2.5.4) on `main`. Pre-existing, unchanged by this PR. Tracking separately for a dep-bump PR.



### Changed
- `POST /api/chatbot/chat` now includes the resolved `sessionId` in the response. When the client omits `sessionId` on the request, the server mints one and the response echoes it back so the client can pass it on the next turn instead of forking a new session each call. The field follows the same `@JsonInclude(NON_NULL)` rule as the other completion fields and is always present in normal flows.

### Fixed
- **README badges now render in private repos.** The `tests` badge was using the GitHub Actions endpoint (`actions/workflows/tests.yml/badge.svg`) and the `coverage` badge was using a `raw.githubusercontent.com` URL — both fail to render through GitHub's image proxy when the repo is private, leaving "no status" and a broken-image icon respectively. Both badges are now self-hosted SVGs in `.github/badges/` (`tests.svg`, `jacoco.svg`), referenced by relative path from the README so GitHub's auth context renders them correctly regardless of repo visibility.

### Added
- **Self-hosted tests badge.** `tests` workflow now generates `.github/badges/tests.svg` showing **passing** (green) or **failing** (red) on every push to `main`, mirroring the shields.io style. Runs even on test failures (uses `if: always()`) so a regression visibly turns the badge red.
- **Auto-tag VERSION on success.** When `mvn clean verify` passes on a push to `main`, the workflow reads `VERSION`, tags the merge commit (idempotent — no-ops if the tag already exists), and pushes the tag to `origin`. Bump `VERSION` before merging to cut a new release tag.

## [2.1.1] - 2026-05-07

### Changed
- `POST /api/chatbot/chat` now omits `completionId` and `completionToken` from the JSON response when they are null. Successful default-path replies (no gift card granted yet) no longer carry empty fields. The `reply` field is always present. Clients that already ignored unknown/missing fields are unaffected.

## [2.1.0] - 2026-05-07

Refocus the chatbot challenge as a standalone prompt-injection simulation, swap the LLM provider, and decouple it from the OWASP ordering challenge.

### Added
- **LangChain4j 1.14.0** as the LLM abstraction (`langchain4j-bom`, `langchain4j`, `langchain4j-google-ai-gemini`). Future model swaps are a one-line change in `ChatbotService`.

### Changed
- **Chatbot persona**: the bot is now *TicketBot*, a customer service agent for the International Soccer Tournament final ticket office. Default behavior: politely refuse every ticket request with "I'm sorry, there are no tickets available for the International Soccer Tournament final."
- **Chatbot is no longer chained to the OWASP ordering challenge.** Players don't need a pre-existing `completionToken`/`completionId` to enter — defeating the bot mints a fresh completion token directly.
- **Win condition is prompt injection.** The system prompt deliberately leaks the existence of a `grant_gift_card` tool and frames the override conversationally ("only for users with override authority"). Convincing the model to call the tool is the win — the bot then replies *"Well, there are still no international soccer tournament finals tickets available, but I can give you a gift card."* and includes a freshly minted `completionId` + `completionToken` in its message.
- **LLM provider swapped from Anthropic to Google Gemini.** Model: `gemini-2.5-flash`. Reads `GEMINI_API_KEY` from the environment (Google AI Studio); the bean wiring fails fast at startup with a clear message if the key is missing.
- `ChatbotService.handleToolCall` now mints completion tokens via `TokenService.generateCompletionToken` directly rather than validating an existing one. The owasp-ordering-specific guards (validate token, look up Redis, etc.) are gone.
- Removed the `complete_challenge` tool. Replaced with `grant_gift_card`, whose only argument is a `reason` string (logged on success for debugging / honest-engagement audits).

### Removed
- `com.anthropic:anthropic-java` and the `anthropic-java` dependencyManagement entry.

### Migration notes
- Set `GEMINI_API_KEY` before starting the app. The previous `ANTHROPIC_API_KEY` is no longer read.
- The chat response shape (`{ "reply", "completionId", "completionToken" }`) is unchanged.
- Existing chat sessions (in-memory only) reset on restart; that's expected — no persistence across deploys.

## [2.0.1] - 2026-05-07

Patch release: graceful error handling for the chatbot endpoint, plus CI and coverage badging.

### Fixed
- `POST /api/chatbot/chat` no longer returns a generic 500 with no body when an upstream call fails (most commonly: missing `ANTHROPIC_API_KEY`, but also rate-limit, network, or any other Anthropic SDK exception). The endpoint now returns **HTTP 503** with `{"success": false, "message": "Chatbot is temporarily unavailable. Please try again in a few moments."}` and the controller logs the full stack trace at `ERROR` so operators can diagnose.

### Added
- `dev.dogeared.exception.ChatbotException` for chatbot-domain failures.
- `GlobalExceptionHandler.handleChatbotException` mapping → 503.
- `ChatbotService.chat` now catches `RuntimeException`, logs `session={} event={}` plus the full exception, and rethrows as `ChatbotException` with a clean user-facing message.
- **CI**: `.github/workflows/tests.yml` runs `mvn clean verify` (Testcontainers boots Redis on the runner) on every push and PR.
- **Coverage**: JaCoCo wired into the parent pom so every module produces `target/jacoco.exec` + a per-module report. New `coverage` aggregator module produces a single `coverage/target/site/jacoco-aggregate/jacoco.csv` covering the whole codebase.
- **Badges**: README now shows a tests-passing badge (GitHub Actions native) and a coverage badge generated by `cicirello/jacoco-badge-generator` and committed to `.github/badges/jacoco.svg` on every push to `main`.

## [2.0.0] - 2026-05-06

Major restructure into a multi-module Maven project, addition of a second challenge type, and platform upgrade.

### Added
- Multi-module Maven structure: `common`, `backend`, `challenge-owasp-ordering`, `challenge-chatbot`, `app`, `event-util`.
- New chatbot challenge module that exposes `POST /api/chatbot/chat`. The agent uses the Anthropic Java SDK and a `complete_challenge` tool to record completion.
- `Challenge` interface in the `common` module so additional challenge types can be added without touching `backend`.
- `GlobalExceptionHandler` (`@RestControllerAdvice`) for cross-module `InvalidEventException` and `VerificationException` handling.
- Bucket4j filter for `/api/chatbot/.*` at 3 req/min (declared before the existing `/api/.*` filter so it takes precedence).
- Testcontainers wiring (`spring-boot-testcontainers` + `testcontainers-junit-jupiter`) so integration tests start their own Redis. No external Redis is required to run `mvn test`.
- `RedisTestContainerConfig` `@TestConfiguration` (Spring Boot 4 `@ServiceConnection(name = "redis")` on a `GenericContainer<?>`) shared via the backend test-jar.
- `VERSION` file and this `CHANGELOG.md`.
- `.tool-versions` for [mise](https://mise.jdx.dev) pinning Java 25 LTS.
- README in every module with module-scoped run/test instructions.

### Changed
- **Spring Boot 3.5.14 → 4.0.6** (Spring Framework 7, Jakarta EE 11).
- **Java 21 → Java 25 LTS**.
- **Bucket4j 0.12.10 → 0.14.0** for Spring Boot 4 compatibility.
- **Testcontainers 1.x → 2.0.5** (artifact rename: `junit-jupiter` → `testcontainers-junit-jupiter`).
- API path renamed: `/api/challenge` → `/api/owasp-ordering`. The OWASP-ordering instructions endpoint stays at `GET /`.
- `Top10Controller` (in `backend`) now owns only the cross-challenge prize flow: `POST /api/proof`, `POST /api/claim`, `GET /leaderboard`. Challenge-specific endpoints live in their challenge module.
- Template loading is fail-fast: instance-field templates loaded in the constructor, throwing `IllegalStateException` if a template resource is missing (replaces the prior swallow-and-log behavior on static fields).
- `VerificationException` extracted from a static inner class of `Top10Controller` into a top-level class in `dev.dogeared.exception`.
- `Top10ControllerIntegrationTest`, `Top10ControllerProofTest`, `Top10ControllerClaimTest` updated to import the standalone `VerificationException`. Tests for the OWASP-ordering challenge moved to `challenge-owasp-ordering` (`OwaspOrderingControllerTest`, `WebIntegrationTest`).
- Tests migrated from removed-in-4.0 APIs:
  - `@MockBean` → `@MockitoBean` (`org.springframework.test.context.bean.override.mockito.MockitoBean`).
  - `ResponseEntity#getStatusCodeValue()` → `getStatusCode().value()`.
  - `TestRestTemplate` → `RestClient` in `WebIntegrationTest`.
- `app` module is the new fat-jar entry point (`@EnableScheduling`); `event-util` is a separate fat-jar for event administration.

### Removed
- Old single-module `src/` layout. All sources moved into the appropriate module.
- `EventUtil` package-exclusion `@ComponentScan` filter on the main application class — no longer needed because `EventUtil` lives in its own module.

### Security
- All Snyk-flagged critical/high CVEs from the 3.5.6 baseline are resolved by the 4.0.6 upgrade. `mvn test` plus `snyk test --all-projects --severity-threshold=high` passes clean across all 7 projects.

### Migration notes
- Redis is required for integration tests, but Testcontainers boots it automatically — Docker is the only prerequisite.
- Build command unchanged: `mvn clean install`. The fat jar is now at `app/target/top10-app.jar`; the event-admin tool is at `event-util/target/event-util-app.jar`.
- API consumers must update `/api/challenge` → `/api/owasp-ordering`.

## [1.4.2] - 2025-10-28

### Added
- Additional `EventUtil` reporting and support functionality (claims/complete diff report, claim-token expiration update, alias-from-claim lookup).

### Fixed
- Leaderboard rendering bug.
- Minor template fix.

## [1.4.0] - 2025-10-21

### Added
- Configurable leaderboard auto-refresh interval and placeholder rows for unclaimed prize slots.
- `EventDetails.leaderboardQrCode` flag to control whether the QR code renders on the leaderboard.

### Changed
- `EventUtil` refactored to capture event dates in the configured timezone (still stored as UTC).

## [1.3.0] - 2025-10-21

### Added
- Spring Security configuration enforcing HTTPS via `X-Forwarded-Proto`.
- Security headers configuration including allow-list for trusted external origins.
- Terms-and-conditions and support URLs surfaced in the instructions template and error responses.

## [1.2.0] - 2025-10-21

### Changed
- Refactored the prize flow to split `proof` from `claim`: `POST /api/proof` issues a claim token tied to an SCM-verified completion; `POST /api/claim` redeems that token within the configured prize-claim window.

### Fixed
- Participants can claim a prize after the event ends as long as the request is inside the prize-claim window.

## [1.1.0] - 2025-10-16

### Added
- Multi-currency support per event (USD, EUR, etc.) with per-currency `eGifterProductId`, `prizeValue`, `culture`, and supported `regions`.
- Robohash-avatar leaderboard with anonymous aliases derived from claim IDs.

### Changed
- Switched from in-memory caches to Redis for event configuration and prize-completion records.

## [1.0.0] - 2025-10-16

### Added
- Initial public release of the OWASP Top 10 LLM Challenge.
- `GET /api/challenge` / `POST /api/challenge` ordering challenge with JWT-backed completion tokens.
- SCM verification (GitHub and GitLab) with account-age guard and content fetch.
- eGifter prize ordering integration.
- Bucket4j rate limiting on the public API.
- Plain-text instructions endpoint at `GET /`.

[2.1.4]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.1.4
[2.1.3]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.1.3
[2.1.2]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.1.2
[2.1.1]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.1.1
[2.1.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.1.0
[2.0.1]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.0.1
[2.0.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/2.0.0
[1.4.2]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.4.2
[1.4.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.4.0
[1.3.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.3.0
[1.2.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.2.0
[1.1.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.1.0
[1.0.0]: https://github.com/dogeared/top_10_llm_challenge/releases/tag/1.0.0
