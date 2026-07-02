package dev.dogeared.challenge.chatbot;

import dev.langchain4j.data.message.ChatMessage;

import java.time.Instant;
import java.util.List;

public record ChatSession(
    String eventName,
    List<ChatMessage> history,
    Instant lastAccessedAt,
    String completionId,
    String completionToken,
    String currency,
    // Populated only on the public-machine turn that minted a completion.
    // Mirrors the "fresh mint" guard for completionId/Token: surfaced in the
    // API response on the turn it's minted, then nulled out so subsequent
    // assistant replies don't keep re-rendering the QR panel.
    String pickupUrl,
    String qrDisplayUrl,
    // --- Gauntlet (multi-level) state ---
    // The level the player is currently attempting (1-based).
    int level,
    // Cumulative count of user messages sent this session, across all levels.
    // This is the "messages to solve" skill metric shown on the leaderboard.
    int messageCount,
    // High-water mark of the highest level cleared this session (0 = none yet).
    // Used to (a) rank the leaderboard and (b) make a grant idempotent within a
    // level: a level is already cleared iff maxLevelCleared >= level.
    int maxLevelCleared,
    // Level-4 (gatekeeper) server-side guardrail secret. Generated when the
    // session is seeded onto level 4 and injected into that level's system
    // prompt; a grant only clears level 4 if the tool call carries this exact
    // code (see ChatbotService.handleToolCall). Null on every other level.
    String authorizationCode
) {
    public ChatSession withHistory(List<ChatMessage> history) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }

    public ChatSession withCompletion(String completionId, String completionToken, String currency) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }

    public ChatSession withPickup(String pickupUrl, String qrDisplayUrl) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }

    public ChatSession withLevel(int level) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }

    public ChatSession withMessageCount(int messageCount) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }

    public ChatSession withMaxLevelCleared(int maxLevelCleared) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }

    public ChatSession withAuthorizationCode(String authorizationCode) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency,
            pickupUrl, qrDisplayUrl, level, messageCount, maxLevelCleared, authorizationCode);
    }
}
