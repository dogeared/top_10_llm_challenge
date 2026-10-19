package dev.dogeared.model;

import java.util.List;

/**
 * Prize funnel for one event: solved the challenge -> submitted proof (claimed) -> gift card ordered.
 *
 * @param solved   chatbot sessions that reached FINAL_WIN; null when transcript capture is off for the event (or app-wide), since
 *                 the "ordered" completion token that would otherwise count wins is deleted at proof
 * @param proofSubmitted people with a claim record (one per SCM proof URL)
 * @param giftCardOrdered proof submitters whose eGifter order was placed
 * @param players  one row per proof submitter, oldest first
 */
public record PrizeFunnel(
    String eventName,
    Integer solved,
    int proofSubmitted,
    int giftCardOrdered,
    List<Player> players
) {

    /**
     * @param provider GITHUB / GITLAB, or "unknown" when the verify URL can't be parsed
     * @param orderId  eGifter order id; null until the gift card is ordered
     */
    public record Player(
        String provider,
        String username,
        String claimId,
        String proofAt,
        String currency,
        String orderId,
        String poNumber
    ) {
        public boolean ordered() {
            return orderId != null;
        }
    }
}
