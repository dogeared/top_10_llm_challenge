package dev.dogeared.service;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The claim window moved from the event onto its currencies in 4.5.0. These cover the two shapes of
 * read that resulted — by chosen currency, and "the latest of any" for token expiry minted before
 * the player picks one — plus the legacy fan-out that keeps pre-4.5.0 Redis events claimable.
 */
class PrizeClaimWindowsTest {

    private static final Instant START = Instant.parse("2026-03-02T14:00:00Z");
    private static final Instant END = Instant.parse("2026-03-06T22:30:00Z");

    private static CurrencyDetails currency(Instant start, Instant end) {
        CurrencyDetails details = new CurrencyDetails();
        details.setClaimStartDate(start);
        details.setClaimEndDate(end);
        return details;
    }

    private static EventDetails eventWith(Map<String, CurrencyDetails> currencies) {
        EventDetails event = new EventDetails();
        event.setCurrencies(currencies == null ? null : new LinkedHashMap<>(currencies));
        return event;
    }

    // --- forCurrency ---

    @Test
    void forCurrency_returnsThatCurrencysOwnWindow() {
        EventDetails event = eventWith(Map.of(
            "USD", currency(START, END),
            "EUR", currency(START, END.plusSeconds(86400))));

        assertThat(PrizeClaimWindows.forCurrency(event, "USD").end()).isEqualTo(END);
        assertThat(PrizeClaimWindows.forCurrency(event, "EUR").end()).isEqualTo(END.plusSeconds(86400));
    }

    @Test
    void forCurrency_matchesCaseInsensitively_becauseTheCodeCameFromAPlayerPayload() {
        EventDetails event = eventWith(Map.of("USD", currency(START, END)));

        PrizeClaimWindows.Window window = PrizeClaimWindows.forCurrency(event, " usd ");

        assertThat(window.isConfigured()).isTrue();
        assertThat(window.start()).isEqualTo(START);
    }

    @Test
    void forCurrency_isUnconfiguredForACurrencyTheEventDoesNotOffer() {
        EventDetails event = eventWith(Map.of("USD", currency(START, END)));

        assertThat(PrizeClaimWindows.forCurrency(event, "EUR").isConfigured()).isFalse();
    }

    @Test
    void forCurrency_isUnconfiguredWhenEitherBoundIsMissing() {
        EventDetails onlyStart = eventWith(Map.of("USD", currency(START, null)));
        EventDetails onlyEnd = eventWith(Map.of("USD", currency(null, END)));

        assertThat(PrizeClaimWindows.forCurrency(onlyStart, "USD").isConfigured()).isFalse();
        assertThat(PrizeClaimWindows.forCurrency(onlyEnd, "USD").isConfigured()).isFalse();
    }

    @Test
    void forCurrency_toleratesNullEventNullCodeAndNoCurrencies() {
        assertThat(PrizeClaimWindows.forCurrency(null, "USD").isConfigured()).isFalse();
        assertThat(PrizeClaimWindows.forCurrency(eventWith(null), "USD").isConfigured()).isFalse();
        assertThat(PrizeClaimWindows.forCurrency(eventWith(Map.of("USD", currency(START, END))), null)
            .isConfigured()).isFalse();
        assertThat(PrizeClaimWindows.forCurrency(eventWith(Map.of("USD", currency(START, END))), "  ")
            .isConfigured()).isFalse();
    }

    // --- latestEnd ---

    @Test
    void latestEnd_isTheLastDeadlineAcrossCurrencies_soATokenOutlivesAnyChoice() {
        EventDetails event = eventWith(Map.of(
            "USD", currency(START, END),
            "EUR", currency(START, END.plusSeconds(86400)),
            "GBP", currency(START, END.minusSeconds(86400))));

        assertThat(PrizeClaimWindows.latestEnd(event)).isEqualTo(END.plusSeconds(86400));
    }

    @Test
    void latestEnd_ignoresCurrenciesWithNoEndDate() {
        EventDetails event = eventWith(Map.of(
            "USD", currency(START, null),
            "EUR", currency(START, END)));

        assertThat(PrizeClaimWindows.latestEnd(event)).isEqualTo(END);
    }

    @Test
    void latestEnd_isNullWhenNoCurrencyHasADeadline() {
        assertThat(PrizeClaimWindows.latestEnd(null)).isNull();
        assertThat(PrizeClaimWindows.latestEnd(eventWith(null))).isNull();
        assertThat(PrizeClaimWindows.latestEnd(eventWith(Map.of()))).isNull();
        assertThat(PrizeClaimWindows.latestEnd(eventWith(Map.of("USD", currency(START, null))))).isNull();
    }

    // --- legacy fan-out ---

    @Test
    void applyLegacyEventWindow_pushesAPre450EventWindowDownOntoItsCurrencies() {
        EventDetails event = eventWith(Map.of(
            "USD", new CurrencyDetails(),
            "EUR", new CurrencyDetails()));
        event.setLegacyPrizeClaimStartDate(START);
        event.setLegacyPrizeClaimEndDate(END);

        PrizeClaimWindows.applyLegacyEventWindow(event);

        assertThat(PrizeClaimWindows.forCurrency(event, "USD").isConfigured()).isTrue();
        assertThat(PrizeClaimWindows.forCurrency(event, "EUR").start()).isEqualTo(START);
        assertThat(PrizeClaimWindows.latestEnd(event)).isEqualTo(END);
    }

    @Test
    void applyLegacyEventWindow_neverOverwritesACurrencysOwnWindow() {
        Instant ownEnd = END.plusSeconds(86400);
        EventDetails event = eventWith(Map.of("USD", currency(START, ownEnd)));
        event.setLegacyPrizeClaimStartDate(START.minusSeconds(86400));
        event.setLegacyPrizeClaimEndDate(END);

        PrizeClaimWindows.applyLegacyEventWindow(event);

        assertThat(PrizeClaimWindows.forCurrency(event, "USD").start()).isEqualTo(START);
        assertThat(PrizeClaimWindows.forCurrency(event, "USD").end()).isEqualTo(ownEnd);
    }

    @Test
    void applyLegacyEventWindow_isANoOpForAModernOrEmptyEvent() {
        EventDetails modern = eventWith(Map.of("USD", currency(START, END)));
        PrizeClaimWindows.applyLegacyEventWindow(modern);
        assertThat(PrizeClaimWindows.forCurrency(modern, "USD").end()).isEqualTo(END);

        // Must not throw on the shapes the Redis read can hand back.
        PrizeClaimWindows.applyLegacyEventWindow(null);
        PrizeClaimWindows.applyLegacyEventWindow(eventWith(null));
    }
}
