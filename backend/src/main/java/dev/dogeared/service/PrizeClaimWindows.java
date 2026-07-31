package dev.dogeared.service;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;

import java.time.Instant;
import java.util.Map;

/**
 * Reads the prize-claim window off an event's currencies.
 *
 * <p>The window is a property of the currency, not the event: an event can offer USD and EUR with
 * different fulfilment deadlines. That leaves two kinds of caller:
 *
 * <ul>
 *   <li>Those that know the currency — {@code /api/proof} (the player named one) and
 *       {@code /api/claim} (it is on the claim record). They use {@link #forCurrency}.
 *   <li>Those that mint a completion token before the player has picked one — the chatbot and
 *       OWASP-ordering challenges. They use {@link #latestEnd}, so the token outlives whichever
 *       currency the player eventually chooses. The real window is still enforced at claim time,
 *       against the chosen currency, so a generous token expiry grants nothing extra.
 * </ul>
 */
public final class PrizeClaimWindows {

    /** One currency's claim window. Either bound is null when the admin hasn't set it. */
    public record Window(Instant start, Instant end) {

        private static final Window UNCONFIGURED = new Window(null, null);

        /** Both bounds present — the only state in which a claim can be accepted. */
        public boolean isConfigured() {
            return start != null && end != null;
        }
    }

    private PrizeClaimWindows() {
    }

    /**
     * The claim window for one currency. Never null: a currency the event doesn't offer (or one
     * with no dates set) comes back unconfigured, which callers reject the same way.
     */
    public static Window forCurrency(EventDetails event, String currencyCode) {
        CurrencyDetails details = currency(event, currencyCode);
        if (details == null) {
            return Window.UNCONFIGURED;
        }
        return new Window(details.getClaimStartDate(), details.getClaimEndDate());
    }

    /**
     * The last moment any currency on this event can be claimed, or null when no currency has an
     * end date. Used for token expiry before a currency is chosen — see the class comment.
     */
    public static Instant latestEnd(EventDetails event) {
        if (event == null || event.getCurrencies() == null) {
            return null;
        }
        Instant latest = null;
        for (CurrencyDetails details : event.getCurrencies().values()) {
            Instant end = details == null ? null : details.getClaimEndDate();
            if (end != null && (latest == null || end.isAfter(latest))) {
                latest = end;
            }
        }
        return latest;
    }

    /**
     * Carry a pre-4.5.0 event-level claim window onto currencies that have none of their own, so an
     * event still living in Redis stays claimable after the upgrade. Called at the two Redis read
     * seams (the app's fallback read and event-util's copy); a no-op for anything else, since only
     * legacy JSON populates those fields. Retire this with the Redis fallback.
     */
    public static void applyLegacyEventWindow(EventDetails event) {
        if (event == null || event.getCurrencies() == null) {
            return;
        }
        Instant legacyStart = event.getLegacyPrizeClaimStartDate();
        Instant legacyEnd = event.getLegacyPrizeClaimEndDate();
        if (legacyStart == null && legacyEnd == null) {
            return;
        }
        for (CurrencyDetails details : event.getCurrencies().values()) {
            if (details == null) {
                continue;
            }
            if (details.getClaimStartDate() == null) {
                details.setClaimStartDate(legacyStart);
            }
            if (details.getClaimEndDate() == null) {
                details.setClaimEndDate(legacyEnd);
            }
        }
    }

    /**
     * Case-insensitive lookup of a currency on the event, or null. Codes are stored upper-case, but
     * the code on a claim record came from a player-supplied payload.
     */
    private static CurrencyDetails currency(EventDetails event, String currencyCode) {
        if (event == null || currencyCode == null || currencyCode.isBlank()) {
            return null;
        }
        Map<String, CurrencyDetails> currencies = event.getCurrencies();
        if (currencies == null) {
            return null;
        }
        CurrencyDetails exact = currencies.get(currencyCode);
        if (exact != null) {
            return exact;
        }
        return currencies.entrySet().stream()
            .filter(entry -> entry.getKey() != null && entry.getKey().equalsIgnoreCase(currencyCode.trim()))
            .map(Map.Entry::getValue)
            .findFirst()
            .orElse(null);
    }
}
