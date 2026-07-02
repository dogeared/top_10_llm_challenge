package dev.dogeared.model;

/**
 * Short-lived handoff record stored in Redis when a prize is minted. The
 * completion token is never surfaced in chat directly; the player is handed a
 * pickup token (opened via the guided redemption wizard — scanned as a QR on a
 * shared kiosk, or opened as a link on a personal device) that the server
 * exchanges for the completion JSON on the pickup page.
 */
public record PickupRecord(
    String completionId,
    String completionToken,
    String currency
) {}
