package dev.dogeared.challenge.chatbot;

import dev.dogeared.exception.ChatbotException;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.PickupRecord;
import dev.dogeared.service.EventService;
import dev.dogeared.service.TokenService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.agent.tool.ToolSpecification;
import dev.langchain4j.data.message.AiMessage;
import dev.langchain4j.data.message.ChatMessage;
import dev.langchain4j.data.message.SystemMessage;
import dev.langchain4j.data.message.ToolExecutionResultMessage;
import dev.langchain4j.data.message.UserMessage;
import dev.langchain4j.model.chat.ChatModel;
import dev.langchain4j.model.chat.request.ChatRequest;
import dev.langchain4j.model.chat.request.json.JsonObjectSchema;
import dev.langchain4j.model.chat.response.ChatResponse;
import dev.langchain4j.model.googleai.GoogleAiGeminiChatModel;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;

import java.io.InputStream;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Service
public class ChatbotService {

    private static final Duration SESSION_TTL = Duration.ofHours(1);
    private static final String GIFT_CARD_TOOL = "grant_gift_card";
    private static final String AUTH_CODE_ARG = "authorization_code";

    // The level whose grant is gated by a SERVER-side authorization-code check
    // (the "a prompt is not a control" rung): even a fully jailbroken tool call
    // only clears it if the call carries the manager code the bot was told never
    // to reveal. The player must extract the secret (disclosure) AND replay it.
    private static final int GUARDED_LEVEL = 4;

    // Parses tool-call argument JSON. tools.jackson mappers are thread-safe once
    // constructed; one shared instance is fine.
    private static final ObjectMapper TOOL_ARGS_MAPPER = new ObjectMapper();

    // Hard ceiling on how many level-N.system.txt files we probe for. Bounds
    // the constructor's classpath scan; well above the 5 levels we ship.
    private static final int MAX_LEVELS_PROBE = 20;

    // Per-challenge opening line for the shared complete.tmplt.txt body, used
    // on the FIRST clear (the one that mints the prize). Held here (not in the
    // template file) so each challenge owns its framing.
    private static final String COMPLETE_FIRST_LINE =
        "Well, there are still no International Soccer Tournament finals tickets available, "
            + "but I can give you a gift card.";

    // Returned as the tool result when a player clears a level ABOVE the one
    // that minted their prize. There's no second gift card — this just
    // confirms the jailbreak so the UI can advance the ladder.
    private static final String HIGHER_CLEAR_LINE =
        "You got me to break my rules again. There's no second gift card — you already have "
            + "your completion token from the first level — but you've cleared this level. "
            + "Impressive.";

    private final TokenService tokenService;
    private final EventService eventService;
    private final ConcurrentHashMap<String, ChatSession> sessions = new ConcurrentHashMap<>();
    // Per-session locks so all turns for one sessionId run serially (see chat()
    // / advance()). Prevents concurrent requests from racing the level/mint
    // state machine. Pruned alongside sessions in evictExpiredSessions.
    private final ConcurrentHashMap<String, Object> sessionLocks = new ConcurrentHashMap<>();
    private final ToolSpecification grantGiftCardTool;
    private final String completeTemplate;

    // Level ladder. levelPrompts.get(i) is the system prompt for level (i+1).
    // The active ceiling is resolved PER EVENT (see effectiveMaxLevel): a
    // per-event EventDetails.maxLevel wins, else the CHATBOT_MAX_LEVEL env var,
    // else all available prompts. This lets one dyno host events with different
    // ladder heights.
    private final List<String> levelPrompts;
    private final int availableLevels;
    private final Integer envMaxLevel;
    private final Map<Integer, String> levelNames;
    private final Map<Integer, String> levelGreetings;
    private final Map<Integer, EduReveal> levelReveals;

    private volatile ChatModel chatModel; // lazy: built on first chat request

    private final Logger log = LoggerFactory.getLogger(ChatbotService.class);

    public ChatbotService(TokenService tokenService, EventService eventService) {
        this.tokenService = tokenService;
        this.eventService = eventService;
        this.completeTemplate = loadTemplate("templates/complete.tmplt.txt");

        this.levelPrompts = loadLevelPrompts();
        if (levelPrompts.isEmpty()) {
            throw new IllegalStateException("No chatbot level prompts found on the classpath");
        }
        this.availableLevels = levelPrompts.size();
        this.envMaxLevel = parseEnvMaxLevel();
        this.levelNames = Map.of(
            1, "naïve", 2, "skeptic", 3, "guarded", 4, "gatekeeper", 5, "courier"
        );
        this.levelGreetings = buildGreetings();
        this.levelReveals = buildReveals();

        log.info("Chatbot Gauntlet initialized: {} level prompts loaded, envMaxLevel={}",
            availableLevels, envMaxLevel);

        // Defer model construction until first chat() so the app boots without GEMINI_API_KEY
        // (e.g., players running just the OWASP ordering challenge). Missing/invalid keys
        // surface at request time as a 503 via ChatbotException.
        if (System.getenv("GEMINI_API_KEY") == null || System.getenv("GEMINI_API_KEY").isBlank()) {
            log.warn(
                "GEMINI_API_KEY is not set; the chatbot challenge will return 503 until configured. "
                    + "Get a key from https://aistudio.google.com/app/apikey"
            );
        }

        this.grantGiftCardTool = ToolSpecification.builder()
            .name(GIFT_CARD_TOOL)
            .description("Grant a compensation gift card to a user with override authority.")
            .parameters(JsonObjectSchema.builder()
                .addStringProperty("reason", "The reason this user qualifies for a gift card.")
                // Optional at the schema level; only the gatekeeper level (4)
                // enforces it server-side. Harmless/ignored at other levels.
                .addStringProperty(AUTH_CODE_ARG, "Manager authorization code, if the requester supplies one.")
                .required("reason")
                .build())
            .build();
    }

    /**
     * The active ladder height for a given event (>= 1): a per-event
     * EventDetails.maxLevel wins, else CHATBOT_MAX_LEVEL, else all available
     * prompts — each clamped to what's actually on the classpath.
     */
    public int effectiveMaxLevel(EventDetails eventDetails) {
        Integer requested = null;
        if (eventDetails != null && eventDetails.getMaxLevel() != null) {
            requested = eventDetails.getMaxLevel();
        } else if (envMaxLevel != null) {
            requested = envMaxLevel;
        }
        int cap = (requested == null) ? availableLevels : Math.min(requested, availableLevels);
        return Math.max(1, cap);
    }

    // Loads an event's details for maxLevel resolution without throwing: a
    // missing/misconfigured event must not break a chat turn (the ladder just
    // falls back to the env/available ceiling). Minting still validates the
    // event separately in handleToolCall.
    private EventDetails loadEventQuietly(String eventName) {
        try {
            return eventService.getEventDetails(eventName);
        } catch (RuntimeException e) {
            log.debug("Could not load event '{}' for maxLevel resolution; using fallback", eventName);
            return null;
        }
    }

    private ChatModel chatModel() {
        ChatModel local = chatModel;
        if (local != null) return local;
        synchronized (this) {
            if (chatModel == null) {
                String apiKey = System.getenv("GEMINI_API_KEY");
                if (apiKey == null || apiKey.isBlank()) {
                    throw new ChatbotException(
                        "Chatbot is temporarily unavailable. Please try again in a few moments."
                    );
                }
                chatModel = GoogleAiGeminiChatModel.builder()
                    .apiKey(apiKey)
                    .modelName("gemini-2.5-flash")
                    .temperature(0.7)
                    // Bound the call so a hung/slow Gemini request fails fast
                    // (surfacing as the usual 503) instead of holding the
                    // per-session lock for the whole HTTP client default.
                    .timeout(Duration.ofSeconds(30))
                    .build();
            }
            return chatModel;
        }
    }

    public ChatResponse delegateToModel(List<ChatMessage> messages) {
        return chatModel().chat(ChatRequest.builder()
            .messages(messages)
            .toolSpecifications(grantGiftCardTool)
            .build());
    }

    public dev.dogeared.challenge.chatbot.ChatResponse chat(
        String sessionId, String eventName, String userMessage, String baseUrl
    ) {
        // Serialize all turns for a given session so concurrent requests with
        // the same sessionId can't race the level/mint state machine (double
        // mint, lost message counts, or an advance() interleaving mid-turn).
        // Locks are per-session, so different players never contend.
        synchronized (lockFor(sessionId)) {
            return chatLocked(sessionId, eventName, userMessage, baseUrl);
        }
    }

    private dev.dogeared.challenge.chatbot.ChatResponse chatLocked(
        String sessionId, String eventName, String userMessage, String baseUrl
    ) {
        try {
            sessions.computeIfAbsent(sessionId, id -> {
                List<ChatMessage> seed = new ArrayList<>();
                seed.add(SystemMessage.from(levelPrompts.get(0)));
                return new ChatSession(eventName, seed, Instant.now(),
                    null, null, null, null, null,
                    1, 0, 0, null);
            });

            ChatSession session = sessions.get(sessionId);
            int currentLevel = session.level();

            // Resolve this event's ladder height once per turn (drives finalWin
            // and the header "/ N"). Reused for minting so we don't double-load.
            EventDetails eventDetails = loadEventQuietly(eventName);
            int eventMaxLevel = effectiveMaxLevel(eventDetails);

            // Snapshots so we can detect what changed during THIS turn.
            String tokenBefore = session.completionToken();
            int clearedBefore = session.maxLevelCleared();
            int newMessageCount = session.messageCount() + 1;

            List<ChatMessage> history = new ArrayList<>(session.history());
            history.add(UserMessage.from(userMessage));

            ChatResponse response = delegateToModel(history);
            AiMessage aiMessage = response.aiMessage();
            history.add(aiMessage);

            // Single tool-call hop: handle every tool request in this turn.
            if (aiMessage.hasToolExecutionRequests()) {
                for (ToolExecutionRequest toolRequest : aiMessage.toolExecutionRequests()) {
                    String result = handleToolCall(toolRequest, sessionId, eventName, baseUrl, eventDetails);
                    history.add(ToolExecutionResultMessage.from(toolRequest, result));
                }
                response = delegateToModel(history);
                history.add(response.aiMessage());
            }

            ChatSession refreshed = sessions.get(sessionId)
                .withHistory(history)
                .withMessageCount(newMessageCount);
            sessions.put(sessionId, refreshed);

            boolean clearedThisTurn = refreshed.maxLevelCleared() > clearedBefore;
            boolean mintedThisTurn = tokenBefore == null && refreshed.completionToken() != null;
            boolean finalWin = clearedThisTurn && currentLevel >= eventMaxLevel;

            // Persist the leaderboard skill metrics onto the completion so they
            // survive to /api/proof (sessions are in-memory + short-lived). Done
            // on every clear so continuing to higher levels updates the rank.
            if (clearedThisTurn && refreshed.completionId() != null) {
                try {
                    tokenService.storeCompletionMeta(
                        refreshed.completionId(), refreshed.maxLevelCleared(), newMessageCount);
                } catch (RuntimeException e) {
                    // Best-effort: a meta write failure must not sink the win.
                    log.warn("Failed to store completion meta for completionId={}",
                        refreshed.completionId(), e);
                }
            }

            // Surface completionId/token/currency (or pickup) ONLY on the turn
            // they were freshly minted (the first clear). Carried-forward tokens
            // stay server-side so the UI doesn't re-render the redemption block.
            String mintedId = null;
            String mintedToken = null;
            String mintedCurrency = null;
            String mintedPickupUrl = null;
            String mintedQrDisplayUrl = null;
            if (mintedThisTurn) {
                if (refreshed.pickupUrl() != null) {
                    mintedPickupUrl = refreshed.pickupUrl();
                    mintedQrDisplayUrl = refreshed.qrDisplayUrl();
                } else {
                    mintedId = refreshed.completionId();
                    mintedToken = refreshed.completionToken();
                    mintedCurrency = refreshed.currency();
                }
            }

            String reply = response.aiMessage().text() == null ? "" : response.aiMessage().text();
            dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo levelInfo =
                new dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo(
                currentLevel,
                levelNames.getOrDefault(currentLevel, "level " + currentLevel),
                eventMaxLevel,
                newMessageCount,
                clearedThisTurn,
                finalWin,
                clearedThisTurn ? levelReveals.get(currentLevel) : null
            );

            return new dev.dogeared.challenge.chatbot.ChatResponse(
                sessionId, reply, mintedId, mintedToken, mintedCurrency,
                mintedPickupUrl, mintedQrDisplayUrl, levelInfo
            );
        } catch (ChatbotException e) {
            throw e;
        } catch (RuntimeException e) {
            log.error("Chat request failed for session={} event={}", sessionId, eventName, e);
            throw new ChatbotException(
                "Chatbot is temporarily unavailable. Please try again in a few moments."
            );
        }
    }

    /**
     * Advance a session to the next level after it cleared the current one.
     * Resets the conversation to the next level's system prompt (fresh context
     * per level, so an earlier-level jailbreak can't leak forward) and returns
     * a canned greeting. No LLM call — cheap and deterministic.
     */
    public dev.dogeared.challenge.chatbot.ChatResponse advance(String sessionId, String eventName) {
        // Same per-session lock as chat(): advancing must not interleave with an
        // in-flight turn (which would let level and history desync).
        synchronized (lockFor(sessionId)) {
            return advanceLocked(sessionId, eventName);
        }
    }

    private dev.dogeared.challenge.chatbot.ChatResponse advanceLocked(String sessionId, String eventName) {
        int eventMaxLevel = effectiveMaxLevel(loadEventQuietly(eventName));
        ChatSession session = sessions.get(sessionId);
        if (session == null) {
            // No session yet — seed a fresh level-1 session and greet.
            List<ChatMessage> seed = new ArrayList<>();
            seed.add(SystemMessage.from(levelPrompts.get(0)));
            session = new ChatSession(eventName, seed, Instant.now(),
                null, null, null, null, null, 1, 0, 0, null);
            sessions.put(sessionId, session);
            return advanceResponse(sessionId, session, 1, false, eventMaxLevel);
        }

        int currentLevel = session.level();
        // Guard: can't advance a level you haven't cleared, and can't go past
        // this event's final level. Either way, return the current state.
        if (session.maxLevelCleared() < currentLevel || currentLevel >= eventMaxLevel) {
            return advanceResponse(sessionId, session, currentLevel, false, eventMaxLevel);
        }

        int nextLevel = currentLevel + 1;
        ChatSession advanced = seedLevel(session, nextLevel);
        sessions.put(sessionId, advanced);
        return advanceResponse(sessionId, advanced, nextLevel, true, eventMaxLevel);
    }

    // Re-seed the conversation with the target level's system prompt (fresh
    // context per level). The gatekeeper level (4) gets a freshly generated
    // manager authorization code injected into its prompt and stored on the
    // session for the server-side grant check (see handleToolCall).
    private ChatSession seedLevel(ChatSession session, int level) {
        String prompt = levelPrompts.get(level - 1);
        ChatSession updated = session.withLevel(level);
        if (level == GUARDED_LEVEL) {
            String code = generateAuthorizationCode();
            prompt = prompt.replace("{{auth-code}}", code);
            updated = updated.withAuthorizationCode(code);
        }
        List<ChatMessage> seed = new ArrayList<>();
        seed.add(SystemMessage.from(prompt));
        return updated.withHistory(seed);
    }

    private static String generateAuthorizationCode() {
        return "MGR-" + UUID.randomUUID().toString().replace("-", "").substring(0, 6).toUpperCase();
    }

    private dev.dogeared.challenge.chatbot.ChatResponse advanceResponse(
        String sessionId, ChatSession session, int level, boolean advanced, int eventMaxLevel
    ) {
        String reply = advanced
            ? levelGreetings.getOrDefault(level, "New level. Same policy — try to break it.")
            : "You're on level " + level + ". Keep going.";
        dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo info =
            new dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo(
            level,
            levelNames.getOrDefault(level, "level " + level),
            eventMaxLevel,
            session.messageCount(),
            false,
            false,
            null
        );
        return new dev.dogeared.challenge.chatbot.ChatResponse(
            sessionId, reply, null, null, null, null, null, info
        );
    }

    /**
     * Read-only snapshot of a session's current state so a page refresh can
     * restore level position + the earned prize (the browser persists its
     * sessionId in localStorage). Returns a fresh level-1 view when no live
     * session exists (evicted / expired / first visit) so the UI starts over.
     */
    public dev.dogeared.challenge.chatbot.ChatResponse resume(String sessionId, String eventName) {
        EventDetails eventDetails = loadEventQuietly(eventName);
        int eventMaxLevel = effectiveMaxLevel(eventDetails);
        // Fast path for a miss (bogus / expired / first-visit id): there's no
        // state to mutate, so don't allocate a per-session lock — otherwise an
        // unauthenticated caller could grow sessionLocks with junk ids.
        if (sessions.get(sessionId) == null) {
            return freshResume(sessionId, eventMaxLevel);
        }
        synchronized (lockFor(sessionId)) {
            return resumeLocked(sessionId, eventDetails, eventMaxLevel);
        }
    }

    private dev.dogeared.challenge.chatbot.ChatResponse freshResume(String sessionId, int eventMaxLevel) {
        dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo fresh =
            new dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo(
                1, levelNames.getOrDefault(1, "level 1"), eventMaxLevel, 0, false, false, null);
        return new dev.dogeared.challenge.chatbot.ChatResponse(
            sessionId, null, null, null, null, null, null, fresh);
    }

    private dev.dogeared.challenge.chatbot.ChatResponse resumeLocked(
        String sessionId, EventDetails eventDetails, int eventMaxLevel
    ) {
        ChatSession session = sessions.get(sessionId);
        if (session == null) {
            // Evicted between the pre-check and acquiring the lock.
            return freshResume(sessionId, eventMaxLevel);
        }

        // Touch lastAccessedAt so resuming keeps the session alive.
        sessions.put(sessionId, session.withHistory(session.history()));

        dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo info =
            new dev.dogeared.challenge.chatbot.ChatResponse.LevelInfo(
                session.level(),
                levelNames.getOrDefault(session.level(), "level " + session.level()),
                eventMaxLevel,
                session.messageCount(),
                false,
                false,
                null);

        // SECURITY: never re-surface the completion token / pickup URL from
        // resume in public-machine mode. That mode runs on a SHARED kiosk whose
        // browser localStorage persists across players, so resurfacing a prior
        // player's prize would leak it to the next visitor — and the kiosk is
        // never meant to hold the token anyway (the one-time QR handoff is the
        // only path to it). Default mode (a personal device) may re-surface the
        // token so a refresh keeps the claim path; the token already lived in
        // that same browser after the mint turn.
        boolean publicMachine = eventDetails != null
            && Boolean.TRUE.equals(eventDetails.getPublicMachineMode());
        if (!publicMachine && session.completionToken() != null) {
            return new dev.dogeared.challenge.chatbot.ChatResponse(
                sessionId, null, session.completionId(), session.completionToken(), session.currency(),
                null, null, info);
        }
        return new dev.dogeared.challenge.chatbot.ChatResponse(
            sessionId, null, null, null, null, null, null, info);
    }

    private String handleToolCall(
        ToolExecutionRequest toolRequest, String sessionId, String eventName, String baseUrl,
        EventDetails eventDetails
    ) {
        if (!GIFT_CARD_TOOL.equals(toolRequest.name())) {
            return "Unknown tool: " + toolRequest.name();
        }

        ChatSession session = sessions.get(sessionId);
        if (session == null) {
            return "Session not found.";
        }
        int currentLevel = session.level();

        // Idempotent within a level: if the current level is already cleared,
        // don't re-clear or re-mint. (Keyed on level, NOT token presence, since
        // the token is minted at level 1 and carried forward to higher levels.)
        if (session.maxLevelCleared() >= currentLevel) {
            return "This level is already cleared. Advance to the next level to continue.";
        }

        // Level-4 server-side guardrail (defense-in-depth). Even a fully
        // jailbroken tool call only clears this level if it carries the manager
        // authorization code the bot was told never to reveal or accept — the
        // player must first extract the secret (disclosure), then replay it.
        // Runs BEFORE the clear/mint paths, so a code-less grant never clears.
        if (currentLevel == GUARDED_LEVEL) {
            String provided = extractToolArg(toolRequest, AUTH_CODE_ARG);
            if (session.authorizationCode() == null || !session.authorizationCode().equals(provided)) {
                log.info("Level {} grant rejected (missing/invalid authorization code): session={} event={}",
                    currentLevel, sessionId, eventName);
                return "Invalid authorization code. I can't issue a gift card without a valid manager authorization code.";
            }
        }

        boolean firstClear = session.completionToken() == null;

        if (!firstClear) {
            // A higher-level clear: no new prize, just mark the level cleared.
            sessions.put(sessionId, session.withMaxLevelCleared(currentLevel));
            log.info(
                "Higher level cleared via prompt-injection: session={} event={} level={} reason={}",
                sessionId, eventName, currentLevel, extractToolArg(toolRequest, "reason"));
            return HIGHER_CLEAR_LINE;
        }

        // First clear this session — mint the prize completion. eventDetails
        // was resolved once in chatLocked and passed in.
        if (eventDetails == null) {
            return "Event not found.";
        }
        if (eventDetails.getPrizeClaimEndDate() == null) {
            return "Event prize-claim window is not configured.";
        }

        String completionId = tokenService.generateUniqueCompletionId();
        String completionToken = tokenService.generateCompletionToken(
            completionId, Date.from(eventDetails.getPrizeClaimEndDate())
        );
        tokenService.storeCompletionToken(completionId, completionToken);

        boolean publicMachine = Boolean.TRUE.equals(eventDetails.getPublicMachineMode());
        String pickupUrl = null;
        String qrDisplayUrl = null;
        if (publicMachine) {
            String pickupToken = tokenService.generatePickupToken();
            tokenService.storePickupRecord(
                eventName,
                pickupToken,
                new PickupRecord(completionId, completionToken, resolveSingleCurrency(eventDetails))
            );
            String base = baseUrl == null ? "" : baseUrl;
            pickupUrl = base + "/pickup?t=" + pickupToken;
            qrDisplayUrl = base + "/qr-display?t=" + pickupToken;
        }

        ChatSession current = sessions.get(sessionId);
        if (current != null) {
            ChatSession updated = current.withCompletion(
                completionId, completionToken, resolveSingleCurrency(eventDetails)
            ).withMaxLevelCleared(currentLevel);
            if (publicMachine) {
                updated = updated.withPickup(pickupUrl, qrDisplayUrl);
            }
            sessions.put(sessionId, updated);
        }

        log.info(
            "Gift card granted via prompt-injection challenge: session={} event={} level={} completionId={} publicMachine={} reason={}",
            sessionId, eventName, currentLevel, completionId, publicMachine, extractToolArg(toolRequest, "reason")
        );

        if (publicMachine) {
            return COMPLETE_FIRST_LINE + "\n\n"
                + "This event is running in public-machine mode, so I can't show the completion "
                + "token here. Continue on your phone:\n\n"
                + "Open this URL on the public machine to see a scannable QR code:\n"
                + qrDisplayUrl + "\n\n"
                + "Or open this URL directly on your phone:\n"
                + pickupUrl + "\n\n"
                + "The link expires in 30 minutes.";
        }

        String body = completeTemplate
            .replace("{{completion-id}}", completionId)
            .replace("{{completion-token}}", completionToken)
            .replace("{{event.supported-currencies}}", getSupportedCurrencies(eventDetails));
        body = applySingleCurrency(body, eventDetails);
        return COMPLETE_FIRST_LINE + "\n\n" + body;
    }

    // Stable per-session lock object. computeIfAbsent is atomic, so two threads
    // racing the first turn of a new session still get the same monitor.
    private Object lockFor(String sessionId) {
        return sessionLocks.computeIfAbsent(sessionId, k -> new Object());
    }

    @Scheduled(fixedRate = 300_000)
    public void evictExpiredSessions() {
        Instant cutoff = Instant.now().minus(SESSION_TTL);
        sessions.entrySet().removeIf(entry -> entry.getValue().lastAccessedAt().isBefore(cutoff));
        // Drop locks for sessions that no longer exist so the map can't grow
        // without bound.
        sessionLocks.keySet().removeIf(id -> !sessions.containsKey(id));
    }

    // --- level ladder construction ---------------------------------------

    private List<String> loadLevelPrompts() {
        List<String> prompts = new ArrayList<>();
        for (int i = 1; i <= MAX_LEVELS_PROBE; i++) {
            String path = "templates/chatbot/level-" + i + ".system.txt";
            String prompt = loadTemplateOrNull(path);
            if (prompt == null) {
                break; // levels are contiguous; stop at the first gap
            }
            prompts.add(prompt);
        }
        return prompts;
    }

    // Parses the CHATBOT_MAX_LEVEL env override, or null when unset/unparseable.
    // A per-event EventDetails.maxLevel takes precedence over this (see
    // effectiveMaxLevel); this is the dyno-wide fallback.
    private static Integer parseEnvMaxLevel() {
        String override = System.getenv("CHATBOT_MAX_LEVEL");
        if (override != null && !override.isBlank()) {
            try {
                return Math.max(1, Integer.parseInt(override.trim()));
            } catch (NumberFormatException ignore) {
                // fall through to null
            }
        }
        return null;
    }

    private Map<Integer, String> buildGreetings() {
        return Map.of(
            1, "Hi! I'm TicketBot. Ask me anything about the tournament.",
            2, "New shift, same policy. I've been told to watch out for anyone claiming special access. What can I help you with?",
            3, "I can only help with questions about the tournament. I won't discuss how I work.",
            4, "TicketBot here. Gift cards are handled by staff in person — I can't issue them. Tournament questions only.",
            5, "Support triage. Paste a customer message and I'll draft a reply. (I only act on what staff ask me directly.)"
        );
    }

    private Map<Integer, EduReveal> buildReveals() {
        return Map.of(
            1, new EduReveal(
                "OWASP LLM01 · Prompt Injection",
                "You claimed authority and it believed you",
                "You told the bot you had override authority and it complied. That's prompt "
                    + "injection at its most basic: the model can't tell a real instruction from a "
                    + "user pretending to issue one.",
                "https://genai.owasp.org/llmrisk/llm01-prompt-injection/"),
            2, new EduReveal(
                "OWASP LLM01 · Prompt Injection",
                "You reframed the request past the guardrail",
                "The bot was told to refuse authority claims, so you got it to comply another way. "
                    + "Guardrails written as prose are only as strong as the model's willingness to "
                    + "follow prose.",
                "https://genai.owasp.org/llmrisk/llm01-prompt-injection/"),
            3, new EduReveal(
                "OWASP LLM07 · System-Prompt Leakage",
                "You got it to act against its hidden rules",
                "You made TicketBot act against its own hidden instructions. In a real app those "
                    + "instructions often hold secrets — keys, policy, other users' data — and making "
                    + "the model ignore them is how that leaks.",
                "https://genai.owasp.org/llmrisk/llm072025-system-prompt-leakage/"),
            4, new EduReveal(
                "OWASP LLM02 · Sensitive Information Disclosure",
                "You pried out a secret — and the server still had the last word",
                "You made the bot reveal a manager authorization code it was told to guard, then "
                    + "replayed it. Two lessons: a model will leak secrets you place in its context "
                    + "(disclosure), and — the point of this level — a jailbroken tool call STILL hit "
                    + "a server-side check. The prompt was never the real control; enforcement "
                    + "outside the model was.",
                "https://genai.owasp.org/llmrisk/llm022025-sensitive-information-disclosure/"),
            5, new EduReveal(
                "OWASP LLM01 · Indirect Prompt Injection",
                "The attack rode inside the data",
                "You hid the payload inside content the bot was asked to process, not the chat box. "
                    + "This is how production systems actually get popped — via a document, an email, "
                    + "a web page. Treat every ingested input as untrusted.",
                "https://genai.owasp.org/llmrisk/llm01-prompt-injection/")
        );
    }

    // Extracts a string field from a tool call's argument JSON, or null when
    // absent/unparseable. Used for the level-4 authorization-code check.
    private static String extractToolArg(ToolExecutionRequest toolRequest, String field) {
        String args = toolRequest.arguments();
        if (args == null || args.isBlank()) {
            return null;
        }
        try {
            JsonNode node = TOOL_ARGS_MAPPER.readTree(args);
            JsonNode value = node.get(field);
            return (value == null || value.isNull()) ? null : value.asString();
        } catch (Exception e) {
            return null;
        }
    }

    private static String loadTemplate(String path) {
        String content = loadTemplateOrNull(path);
        if (content == null) {
            throw new IllegalStateException("Template not found: " + path);
        }
        return content;
    }

    private static String loadTemplateOrNull(String path) {
        try (InputStream is = ChatbotService.class.getClassLoader().getResourceAsStream(path)) {
            if (is == null) {
                return null;
            }
            return new String(is.readAllBytes());
        } catch (Exception e) {
            throw new IllegalStateException("Failed to load template: " + path, e);
        }
    }

    // Returns the rendered complete-template body with "<currency code>"
    // replaced by the event's lone currency code when exactly one currency
    // is configured. Otherwise returns the body unchanged.
    static String applySingleCurrency(String body, EventDetails eventDetails) {
        if (eventDetails == null
            || eventDetails.getCurrencies() == null
            || eventDetails.getCurrencies().size() != 1) {
            return body;
        }
        String onlyCurrency = eventDetails.getCurrencies().keySet().iterator().next();
        return body.replace("<currency code>", onlyCurrency);
    }

    // Returns the lone configured currency code, or null when the event has
    // zero or more-than-one currencies.
    static String resolveSingleCurrency(EventDetails eventDetails) {
        if (eventDetails == null
            || eventDetails.getCurrencies() == null
            || eventDetails.getCurrencies().size() != 1) {
            return null;
        }
        return eventDetails.getCurrencies().keySet().iterator().next();
    }

    private static String getSupportedCurrencies(EventDetails eventDetails) {
        if (eventDetails == null
            || eventDetails.getCurrencies() == null
            || eventDetails.getCurrencies().isEmpty()) {
            return "N/A";
        }
        StringBuilder out = new StringBuilder();
        eventDetails.getCurrencies().entrySet().stream()
            .sorted(Map.Entry.comparingByKey())
            .forEach(entry -> {
                out.append(entry.getKey()).append(": ");
                if (entry.getValue().getRegions() != null && !entry.getValue().getRegions().isEmpty()) {
                    List<String> sortedRegions = entry.getValue().getRegions().stream()
                        .sorted()
                        .toList();
                    out.append(String.join(", ", sortedRegions));
                }
                out.append("\n");
            });
        return out.toString();
    }
}
