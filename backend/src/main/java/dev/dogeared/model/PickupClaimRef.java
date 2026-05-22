package dev.dogeared.model;

/**
 * Reverse-index entry written after a successful /api/proof: maps a
 * completionId back to the claimId/claimToken pair the player needs to
 * call /api/claim. Used by the pickup page so it can resume a half-finished
 * flow without persisting anything client-side.
 */
public record PickupClaimRef(
    String claimId,
    String claimToken
) {}
