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
    String qrDisplayUrl
) {
    public ChatSession withHistory(List<ChatMessage> history) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency, pickupUrl, qrDisplayUrl);
    }

    public ChatSession withCompletion(String completionId, String completionToken, String currency) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency, pickupUrl, qrDisplayUrl);
    }

    public ChatSession withPickup(String pickupUrl, String qrDisplayUrl) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency, pickupUrl, qrDisplayUrl);
    }
}
