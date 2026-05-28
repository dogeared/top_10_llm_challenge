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
    String qrDisplayUrl
) {}
