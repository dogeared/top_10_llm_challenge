package dev.dogeared.challenge.chatbot;

import dev.langchain4j.data.message.ChatMessage;

import java.time.Instant;
import java.util.List;

public record ChatSession(
    String eventName,
    List<ChatMessage> history,
    Instant lastAccessedAt,
    String completionToken
) {
    public ChatSession withHistory(List<ChatMessage> history) {
        return new ChatSession(eventName, history, Instant.now(), completionToken);
    }

    public ChatSession withCompletionToken(String completionToken) {
        return new ChatSession(eventName, history, Instant.now(), completionToken);
    }
}
