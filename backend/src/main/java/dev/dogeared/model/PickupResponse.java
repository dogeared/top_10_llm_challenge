package dev.dogeared.model;

import com.fasterxml.jackson.annotation.JsonInclude;

/**
 * Wire shape for GET /api/pickup. The first three fields come from the
 * persisted PickupRecord (Redis key pickup:<event>:<token>). The optional
 * claimId/claimToken come from a separately-indexed PickupClaimRef
 * (pickup_claim:<event>:<completionId>), populated after a successful
 * /api/proof — null when proof hasn't been submitted yet so the page knows
 * to keep step 4 hidden.
 */
@JsonInclude(JsonInclude.Include.NON_NULL)
public record PickupResponse(
    String completionId,
    String completionToken,
    String currency,
    String claimId,
    String claimToken,
    // Rendered /api/claim response text, set only when the player has
    // already redeemed the prize. The page uses this to re-show the gift
    // card claim link and lock step 4.
    String claimResponse,
    // True when the page should claim the prize for the player instead of
    // waiting for a tap: public-machine events, once proof is in and the
    // claim window for THIS claim's currency is open. Server-decided — the
    // page can't know the window, and /api/claim revalidates it anyway, so
    // a tampered false/true only costs the player the automatic step.
    boolean autoClaim
) {}
