package dev.dogeared.challenge.chatbot;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatResponse(
    String sessionId,
    String reply,
    String completionId,
    String completionToken,
    // Resolved server-side: present (e.g. "USD") only when the event has
    // exactly one currency configured AND this turn freshly minted a token.
    // The UI uses it to put a concrete value in the canonical redemption
    // JSON; null leaves the "<currency code>" placeholder.
    String currency,
    // Public-machine handoff. When the event has publicMachineMode=true and
    // this turn freshly minted a completion, completionId/completionToken are
    // null and these two URLs are populated instead. The chatbot UI renders
    // a QR panel pointing at qrDisplayUrl (the public-machine landing page);
    // the player scans it and continues at pickupUrl on their phone.
    String pickupUrl,
    String qrDisplayUrl,
    // The player's public leaderboard alias, derived deterministically from
    // the completion id (see AliasUtils) — the SAME value shown on
    // /leaderboard, so the player can find themselves there. Present once a
    // completion has been earned this session; null before then. This is a
    // public identifier, NOT the completion token, so surfacing it in the UI
    // preserves the "token never leaves the server" contract. Suppressed on a
    // shared public kiosk's resume (mirrors the pickup-URL suppression).
    String alias,
    // Gauntlet (multi-level) state for this turn. Always present on chat and
    // advance responses so the UI can render the level indicator + attempt
    // counter; null only in degenerate/legacy construction.
    LevelInfo level
) {
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record LevelInfo(
        // Level the player is currently attempting (1-based).
        int current,
        // Human label for the current level (e.g. "guarded").
        String name,
        // Total number of levels configured for this deployment.
        int maxLevel,
        // Cumulative user messages this session ("messages to solve").
        int totalMessages,
        // True only on the turn a level was just beaten.
        boolean cleared,
        // True when the level just cleared was the final level.
        boolean finalWin,
        // The teaching payload for the level just cleared; null unless cleared.
        EduReveal reveal,
        // Plain-language goal for the current level, shown under the header so
        // the player always knows what to aim for. Present on every turn.
        String objective
    ) {}
}
