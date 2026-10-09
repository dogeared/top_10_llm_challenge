package dev.dogeared.event;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.EventDetails.CurrencyDetails;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * EventStore against the full test context (H2, Hibernate-generated schema — the shape
 * V4__create_events.sql mirrors for Postgres). {@code @Transactional} rolls back each method for
 * isolation. The Postgres DDL itself is validated separately by EventsMigrationTest.
 */
@SpringBootTest
@ActiveProfiles("test")
@Transactional
class EventStoreTest {

    @Autowired
    private EventStore store;

    private static EventDetails sampleUsdEvent() {
        EventDetails d = new EventDetails(50, 3,
            Instant.parse("2026-07-16T14:00:00Z"), Instant.parse("2026-07-17T03:59:00Z"), "America/New_York");
        CurrencyDetails usd = new CurrencyDetails();
        usd.seteGifterProductId("MGWGCPB");
        usd.setPrizeValue(15);
        usd.setCulture("en-US");
        usd.setRegions(List.of("United States of America"));
        usd.setClaimStartDate(Instant.parse("2026-07-16T14:00:00Z"));
        usd.setClaimEndDate(Instant.parse("2026-07-20T03:59:00Z"));
        d.setCurrencies(Map.of("USD", usd));
        d.setTimezone("America/New_York");
        d.setMaxLevel(4);
        return d;
    }

    // Unique, prefixed names + non-exclusive assertions: this shares one @SpringBootTest context
    // with the rest of the suite, so it must not assume the events table is otherwise empty.
    private static final String P = "estore-";

    @Test
    void saveThenFind_roundTripsEveryFieldIncludingCurrencies() {
        EventDetails sample = sampleUsdEvent();
        sample.setChatbotTheme("you're a helpful weather chatbot");
        store.save(P + "roundtrip", sample);

        EventDetails found = store.find(P + "roundtrip").orElseThrow();
        assertThat(found.getChatbotTheme()).isEqualTo("you're a helpful weather chatbot");
        assertThat(found.getMaxPrizes()).isEqualTo(50);
        assertThat(found.getClaimedPrizes()).isEqualTo(3);
        assertThat(found.getStartDate()).isEqualTo(Instant.parse("2026-07-16T14:00:00Z"));
        assertThat(found.getTimezone()).isEqualTo("America/New_York");
        assertThat(found.getMaxLevel()).isEqualTo(4);
        assertThat(found.getCurrencies()).containsOnlyKeys("USD");
        CurrencyDetails usd = found.getCurrencies().get("USD");
        assertThat(usd.geteGifterProductId()).isEqualTo("MGWGCPB");
        assertThat(usd.getPrizeValue()).isEqualTo(15);
        assertThat(usd.getRegions()).containsExactly("United States of America");
        assertThat(usd.getClaimStartDate()).isEqualTo(Instant.parse("2026-07-16T14:00:00Z"));
        assertThat(usd.getClaimEndDate()).isEqualTo(Instant.parse("2026-07-20T03:59:00Z"));
    }

    @Test
    void save_replacesCurrenciesWholesale() {
        store.save(P + "curr", sampleUsdEvent());

        EventDetails updated = sampleUsdEvent();
        CurrencyDetails eur = new CurrencyDetails();
        eur.seteGifterProductId("MGWGCPGREURB");
        eur.setPrizeValue(20);
        updated.setCurrencies(Map.of("EUR", eur));   // USD dropped, EUR added
        store.save(P + "curr", updated);

        assertThat(store.find(P + "curr").orElseThrow().getCurrencies()).containsOnlyKeys("EUR");
    }

    @Test
    void save_defaultsNullClaimedPrizesToZero() {
        store.save(P + "fresh", new EventDetails(10, null, Instant.now(), Instant.now(), "UTC"));
        assertThat(store.find(P + "fresh").orElseThrow().getClaimedPrizes()).isZero();
    }

    @Test
    void names_returnsSortedNames_andExistsReflectsState() {
        store.save(P + "bravo", sampleUsdEvent());
        store.save(P + "alpha", sampleUsdEvent());

        List<String> names = store.names();
        assertThat(names).contains(P + "alpha", P + "bravo");
        assertThat(names).isSorted();                                  // names() sorts
        assertThat(store.exists(P + "alpha")).isTrue();
        assertThat(store.exists(P + "absent-xyz")).isFalse();
    }

    @Test
    void delete_removesTheEventAndItsCurrencies() {
        store.save(P + "del", sampleUsdEvent());
        store.delete(P + "del");
        assertThat(store.find(P + "del")).isEmpty();
    }

    @Test
    void incrementClaimed_isAtomicAndStopsAtMax() {
        store.save(P + "claim", new EventDetails(2, 0, Instant.now(), Instant.now(), "UTC"));

        assertThat(store.incrementClaimed(P + "claim")).isTrue();   // 0 -> 1
        assertThat(store.incrementClaimed(P + "claim")).isTrue();   // 1 -> 2
        assertThat(store.incrementClaimed(P + "claim")).isFalse();  // exhausted at max
        assertThat(store.find(P + "claim").orElseThrow().getClaimedPrizes()).isEqualTo(2);
    }

    @Test
    void incrementClaimed_isFalseForAMissingEvent() {
        assertThat(store.incrementClaimed("ghost")).isFalse();
    }
}
