package dev.dogeared.challenge.chatbot;

import com.anthropic.models.messages.MessageParam;

import java.time.Instant;
import java.util.List;

public record ChatSession(
    String eventName,
    List<MessageParam> history,
    Instant lastAccessedAt,
    String completionToken
) {
    public ChatSession withHistory(List<MessageParam> history) {
        return new ChatSession(eventName, history, Instant.now(), completionToken);
    }

    public ChatSession withCompletionToken(String completionToken) {
        return new ChatSession(eventName, history, Instant.now(), completionToken);
    }

    public ChatSession touch() {
        return new ChatSession(eventName, history, Instant.now(), completionToken);
    }
}
