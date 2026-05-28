package dev.dogeared.model;

/**
 * Short-lived handoff record stored in Redis when an event runs in
 * public-machine mode. The public machine never sees the completion token
 * directly; it gets a pickup token that the player scans (via QR) to load
 * the completion JSON on their own device.
 */
public record PickupRecord(
    String completionId,
    String completionToken,
    String currency
) {}
