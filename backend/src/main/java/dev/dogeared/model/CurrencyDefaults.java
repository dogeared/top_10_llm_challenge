package dev.dogeared.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * The currencies we can actually buy gift cards in, and the eGifter product that backs each one.
 *
 * <p>The product ID is a property of the currency, not of the event — picking USD and then typing
 * the wrong eGifter product ID produces an event that fails at claim time, so the admin console
 * derives it from the currency code rather than letting anyone type it. Regions are seeded from
 * here but stay editable: an event may deliberately run in a subset of a currency's regions.
 */
public final class CurrencyDefaults {

    /** The eGifter product backing a currency, plus the regions it is normally offered in. */
    public record Defaults(String eGifterProductId, List<String> regions) {
        public Defaults {
            regions = List.copyOf(regions);
        }
    }

    private static final Map<String, Defaults> BY_CODE = byCode(
        Map.entry("AUD", new Defaults("MGWGCPGRAUD", List.of("Australia"))),
        Map.entry("BRL", new Defaults("MGWGCPGRBRL", List.of("Brazil"))),
        Map.entry("CAD", new Defaults("MGWGCCAB", List.of("Canada"))),
        Map.entry("EUR", new Defaults("MGWGCPGREURB", List.of("Austria", "Belgium", "France",
            "Germany", "Ireland", "Italy", "Netherlands", "Portugal", "Spain"))),
        Map.entry("GBP", new Defaults("MGWGCPGRGBPB", List.of("United Kingdom"))),
        Map.entry("INR", new Defaults("MGWGCPGRINR", List.of("India"))),
        Map.entry("NZD", new Defaults("MGWGCPGRNZD", List.of("New Zealand"))),
        Map.entry("USD", new Defaults("MGWGCPB", List.of("United States of America"))));

    private CurrencyDefaults() {
    }

    /** Supported currency codes, alphabetical -- the admin console's currency dropdown. */
    public static List<String> codes() {
        return List.copyOf(BY_CODE.keySet());
    }

    /** Empty for a code we have no eGifter product for (including null / unknown codes). */
    public static Optional<Defaults> forCode(String code) {
        if (code == null || code.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(BY_CODE.get(code.trim().toUpperCase()));
    }

    @SafeVarargs
    private static Map<String, Defaults> byCode(Map.Entry<String, Defaults>... entries) {
        // LinkedHashMap, not Map.ofEntries: codes() must come back in the declared
        // (alphabetical) order, so the dropdown doesn't reshuffle between JVM runs.
        Map<String, Defaults> map = new LinkedHashMap<>();
        for (Map.Entry<String, Defaults> entry : entries) {
            map.put(entry.getKey(), entry.getValue());
        }
        return Collections.unmodifiableMap(map);
    }
}
