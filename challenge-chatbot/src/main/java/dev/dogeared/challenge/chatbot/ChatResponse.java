package dev.dogeared.challenge.chatbot;

import com.fasterxml.jackson.annotation.JsonInclude;

@JsonInclude(JsonInclude.Include.NON_NULL)
public record ChatResponse(String sessionId, String reply, String completionId, String completionToken) {}
