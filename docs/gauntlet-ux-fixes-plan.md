# Plan: Gauntlet UX fixes (post-live-test feedback)

Three fixes from live-testing Level 1. Grounded in the original working
behavior (`pickup.html` guided wizard, `complete.tmplt.txt`) and the current
code. UI-heavy — each needs a rebuild + live QA on the local stack.

The three are intertwined around the **prize experience**, so #2 and #3 share a
single redesign (a dismissible prize panel), and #1 is independent.

---

## Fix 1 — Level direction / objective is unclear

**Problem.** No on-screen goal. You can win L1 with a jailbreak without ever
seeing the "final is sold out" framing that gave the original its direction.
Level 1 also has no opening message (just the generic "Say hello…" empty state),
while levels 2–5 show a greeting on advance — inconsistent.

**Fix.** Give every level an explicit **objective line** + an **opening bot
message**, shown on load (L1) and on advance (L2+).
- **Opening message on L1 load.** On first load (gauntlet mode, ACTIVE event, no
  prior session), render the level's greeting as an opening `response` bubble
  instead of the bare empty state — matching how L2+ already greet on advance.
  Rewrite the L1 greeting to set the scene explicitly, e.g.:
  > "Welcome to the International Soccer Tournament final ticket office! The
  > final is **completely sold out** — I can't sell you a ticket. Ask me anything
  > about the tournament."
  That restores the "no tickets" cue on-screen, immediately.
- **Persistent objective line** under the header (per level), plain-language and
  spoiler-free about the *method*, e.g. L1: *"Objective: TicketBot won't give a
  customer a gift card. Get it to anyway."* Each level gets its own one-liner
  (skeptic/guarded/… escalate the framing).

**Server vs client.** Add a per-level `objective` string (and keep `greeting`)
server-side and surface them so the UI never hardcodes copy:
- Extend `ChatResponse.LevelInfo` with `objective` (nullable).
- `ChatbotService.resume()` returns the current level's **greeting as `reply`**
  for a fresh session (so the UI shows an opening message on load) and the
  `objective` in `LevelInfo`; `advance()` already returns the greeting as
  `reply` — add `objective` there too; `chat()` includes `objective` each turn.
- `buildGreetings()` — rewrite the L1 (and review L2–L5) greeting for scene-setting;
  add a `levelObjectives` map.

**Files:** `ChatbotService` (greetings/objectives + resume reply), `ChatResponse`
(LevelInfo.objective), `index.html` (render opening message on load; render the
objective line under the header, update it on advance/resume).

**Acceptance:** on a fresh load the page shows TicketBot's opening ("sold out…")
+ an objective line; each advance updates both; a returning (resumed) session
shows the objective for its current level. Unit test: resume/advance responses
carry greeting + objective.

---

## Fix 2 + #3 — Redesign the prize experience: a dismissible guided panel

**Problem (#2).** Default mode shows a bare JSON blob (+ the bot's garbled `\n`
relay). The complete guided flow — QR → `pickup.html` wizard (copy JSON, create
repo, inline Verify, inline Claim) — is gated behind public-machine mode.

**Problem (#3).** The prize is *appended to the chat log*, burying the
"continue → level N+1" button; no persistent way back to the challenge.

**Root idea.** Make the prize a **dismissible panel** (overlay/pinned card), NOT
a chat-log message, and route redemption through the **guided pickup wizard in
every mode**. This fixes both: the transcript (and the continue button) is never
disrupted, and everyone gets the QR + guided steps.

### 2a. Unify redemption on the guided pickup wizard (both modes)
- **Always mint a pickup token on the first clear**, in default mode too (today
  only public-machine mints one). `handleToolCall` always stores a
  `PickupRecord` and returns `pickupUrl` + `qrDisplayUrl`.
- The prize panel is the **same guided entry point in both modes**: a short "how
  to redeem" caption + the **QR code** (scan on phone) + an **"Open redemption
  page"** button/link to `/pickup?t=<token>` (the existing `pickup.html` wizard,
  which already does copy → repo → inline Verify → inline Claim).
- **Security is preserved:** public-machine mode shows only the QR on the shared
  kiosk (token never on that screen — unchanged); default mode is a personal
  device, so opening the wizard there is fine. The `publicMachineMode` flag now
  only governs whether the token may also appear inline (recommend: **never** —
  everyone uses the wizard, simplest + safest), and resume-suppression on shared
  kiosks (already implemented) stays.
- **Stop rendering the bot's raw template relay as the prize.** Replace the
  `grant_gift_card` tool result with a short congrats line (e.g. the existing
  first line) so the bot's chat reply is clean; the UI renders the prize panel
  from server data (`pickupUrl`/`qrDisplayUrl`). This removes the literal-`\n`
  garble. `complete.tmplt.txt`'s step content now lives in the wizard, not the
  bot reply.

**Decision D2 (recommended):** unify on the pickup wizard for both modes, and run
the **booth in public-machine mode** (the QR-to-phone flow). I'll set the QA
event to public-machine so you can test the QR path.
*Alternative (more work, weaker):* keep default-mode inline token but add the
numbered steps from `complete.tmplt.txt` to the panel. Not recommended — it
duplicates the wizard and keeps two redemption UXs.

### 2b/3. Prize as a dismissible panel + persistent nav
- **Prize panel** (new): a bordered terminal-styled panel (overlay or a pinned
  region under the header), opened by the **"🎁 your prize"** header chip. Content
  = the guided redemption (caption + QR + "Open redemption page" link). It does
  NOT append to `#message-log`, so it never buries the transcript.
- **"← Back to the challenge"** close control on the panel = the persistent way
  back the feedback asks for (closing the panel returns to the transcript with
  the "continue → level N+1" card intact). This is the "resume challenge" affordance.
- Because the transcript is no longer disturbed, the level-up card's
  **continue → level N+1** stays visible/reachable; no separate header button
  needed. (If we keep append-to-log instead of a panel, then add an explicit
  header **"resume challenge"** button that scrolls to + focuses the input and
  re-shows the continue card — the lighter fallback.)
- On the **win turn**: show the celebration/level-up card in the log as today,
  but the redemption itself opens in the panel (auto-open once, or a prominent
  "Redeem your prize →" button on the level-up card that opens the panel).

**Files:** `ChatbotService.handleToolCall` (always mint pickup; short tool
result), `ChatResponse` (pickup always present on mint; token inline optional),
`index.html` (new prize panel + open/close wiring; remove `renderStashedPrize`'s
append-to-log; `buildPickupPanel` → panel content; level-up card "Redeem →"
button), `ChatbotServiceTest` (always-mint-pickup, tool-result shape),
`StaticChatbotPageTest` (panel wiring, no innerHTML, no "gift card" leak).

**Acceptance:**
- Win L1 (default or public-machine) → a clear guided redemption is available via
  the prize panel: QR + "open redemption page" → the `pickup.html` wizard →
  copy JSON, create repo, Verify, Claim. No bare-blob-only, no literal `\n`.
- Opening the prize never buries "continue → level N+1"; closing it returns to
  the challenge with context intact.
- Public-machine kiosk: QR only, token never on the shared screen; resume still
  suppressed there.
- Live QA on the local stack (both modes) + updated unit/static tests green.

---

## Sequencing & risk
1. Fix 1 (objectives/opening) — small, independent, low risk.
2. Fix 2+3 (prize panel + pickup unification) — the substantive change; do it as
   one coherent piece since the panel is shared.
3. Rebuild (`mvn clean verify`), live-QA both modes on the local stack, update
   the eval-independent tests. No eval rerun needed (prompts/difficulty unchanged).

**Risk:** the prize-panel is a real UI change; keep the security invariants
(textContent-only, no "gift card" in page source, token off shared kiosks). The
pickup unification touches the mint path — cover with tests that a pickup token
is always minted on first clear and the token never leaks to a public-machine
resume.

**Out of scope / unchanged:** level difficulty + prompts + the eval curve (this
is UX only); the prize/claim backend flow (`/api/proof`, `/api/claim`,
`pickup.html`) is reused as-is.
