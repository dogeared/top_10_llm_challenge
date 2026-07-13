package dev.dogeared.model;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class CurrencyDefaultsTest {

    /**
     * A wrong product ID produces an event that only fails at claim time, when someone is standing
     * there waiting for a gift card. Pin every one.
     */
    @ParameterizedTest
    @CsvSource({
        "AUD, MGWGCPGRAUD",
        "BRL, MGWGCPGRBRL",
        "CAD, MGWGCCAB",
        "EUR, MGWGCPGREURB",
        "GBP, MGWGCPGRGBPB",
        "INR, MGWGCPGRINR",
        "NZD, MGWGCPGRNZD",
        "USD, MGWGCPB",
    })
    void mapsEachCurrencyToItsEGifterProduct(String code, String productId) {
        assertThat(CurrencyDefaults.forCode(code)).get()
            .extracting(CurrencyDefaults.Defaults::eGifterProductId)
            .isEqualTo(productId);
    }

    @Test
    void eurCoversTheEurozoneRegions() {
        assertThat(CurrencyDefaults.forCode("EUR")).get()
            .extracting(CurrencyDefaults.Defaults::regions)
            .isEqualTo(java.util.List.of("Austria", "Belgium", "France", "Germany", "Ireland",
                "Italy", "Netherlands", "Portugal", "Spain"));
    }

    @Test
    void everyCurrencyHasAtLeastOneRegion() {
        assertThat(CurrencyDefaults.codes()).allSatisfy(code ->
            assertThat(CurrencyDefaults.forCode(code)).get()
                .extracting(CurrencyDefaults.Defaults::regions)
                .asInstanceOf(org.assertj.core.api.InstanceOfAssertFactories.LIST)
                .isNotEmpty());
    }

    @Test
    void codesAreStablyOrderedForTheDropdown() {
        assertThat(CurrencyDefaults.codes())
            .containsExactly("AUD", "BRL", "CAD", "EUR", "GBP", "INR", "NZD", "USD");
    }

    @Test
    void lookupIsCaseAndWhitespaceInsensitive() {
        assertThat(CurrencyDefaults.forCode(" usd ")).isEqualTo(CurrencyDefaults.forCode("USD"));
    }

    @Test
    void unknownOrMissingCodeHasNoDefaults() {
        assertThat(CurrencyDefaults.forCode("JPY")).isEmpty();
        assertThat(CurrencyDefaults.forCode(null)).isEmpty();
        assertThat(CurrencyDefaults.forCode("  ")).isEmpty();
    }

    @Test
    void regionsCannotBeMutatedThroughTheDefaults() {
        var regions = CurrencyDefaults.forCode("USD").orElseThrow().regions();
        assertThatThrownBy(() -> regions.add("Canada"))
            .isInstanceOf(UnsupportedOperationException.class);
    }
}
