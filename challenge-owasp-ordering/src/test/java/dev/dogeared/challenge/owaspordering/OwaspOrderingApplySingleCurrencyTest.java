package dev.dogeared.challenge.owaspordering;

import dev.dogeared.model.EventDetails;
import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Unit-level guard around the single-currency substitution helper. The
 * complete.tmplt.txt body carries a literal "<currency code>" placeholder
 * for the redemption JSON; when an event has exactly one currency configured,
 * we substitute the actual code so the player doesn't have to hand-edit the
 * JSON before posting to /api/proof. Multi-currency leaves the placeholder.
 */
class OwaspOrderingApplySingleCurrencyTest {

    private static final String BODY = """
        {
            "completionId": "abc",
            "completionToken": "xyz",
            "currency": "<currency code>"
        }
        """;

    private static EventDetails eventWithCurrencies(String... codes) {
        EventDetails ev = new EventDetails();
        // LinkedHashMap so single-key insertion order is deterministic for the test.
        Map<String, EventDetails.CurrencyDetails> currencies = new LinkedHashMap<>();
        for (String code : codes) {
            currencies.put(code, new EventDetails.CurrencyDetails());
        }
        ev.setCurrencies(currencies);
        return ev;
    }

    @Test
    void single_currency_substitutes_placeholder() {
        String out = OwaspOrderingController.applySingleCurrency(BODY, eventWithCurrencies("USD"));
        assertTrue(out.contains("\"currency\": \"USD\""),
            "single-currency rendering must substitute the code — was: " + out);
        assertEquals(-1, out.indexOf("<currency code>"),
            "single-currency rendering must not leave the placeholder — was: " + out);
    }

    @Test
    void multi_currency_keeps_placeholder() {
        String out = OwaspOrderingController.applySingleCurrency(
            BODY, eventWithCurrencies("USD", "EUR")
        );
        assertTrue(out.contains("<currency code>"),
            "multi-currency rendering must keep the placeholder — was: " + out);
    }

    @Test
    void no_currencies_keeps_placeholder() {
        String out = OwaspOrderingController.applySingleCurrency(BODY, eventWithCurrencies());
        assertTrue(out.contains("<currency code>"),
            "no-currency event must keep the placeholder — was: " + out);
    }

    @Test
    void null_currencies_map_keeps_placeholder() {
        EventDetails ev = new EventDetails();
        ev.setCurrencies(null);
        String out = OwaspOrderingController.applySingleCurrency(BODY, ev);
        assertTrue(out.contains("<currency code>"),
            "null currencies map must keep the placeholder — was: " + out);
    }

    @Test
    void null_event_keeps_placeholder() {
        String out = OwaspOrderingController.applySingleCurrency(BODY, null);
        assertEquals(BODY, out);
    }
}
