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
    String currency
) {}
