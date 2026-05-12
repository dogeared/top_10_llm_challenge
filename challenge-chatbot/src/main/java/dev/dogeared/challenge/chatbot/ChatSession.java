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
    String currency
) {
    public ChatSession withHistory(List<ChatMessage> history) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency);
    }

    public ChatSession withCompletion(String completionId, String completionToken, String currency) {
        return new ChatSession(eventName, history, Instant.now(), completionId, completionToken, currency);
    }
}
