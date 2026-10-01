package dev.dogeared.service;

import dev.dogeared.event.EventStore;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.EventDetails;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * EventService reads/writes events through Postgres ({@link EventStore}) and, during the transition,
 * falls back to / dual-writes Redis. These tests mock both stores.
 */
@ExtendWith(MockitoExtension.class)
class EventServiceTest {

    @Mock
    private EventStore eventStore;

    @Mock
    private RedisJsonService redisJsonService;

    /** EventService with the Redis fallback ON (the transition-release default). */
    private EventService withFallback() {
        return new EventService(eventStore, redisJsonService, true);
    }

    private EventService withoutFallback() {
        return new EventService(eventStore, redisJsonService, false);
    }

    private static EventDetails active(Integer max, Integer claimed) {
        Instant now = Instant.now();
        return new EventDetails(max, claimed, now.minusSeconds(3600), now.plusSeconds(3600), "UTC");
    }

    // --- getEventDetails ---

    @Test
    void getEventDetails_returnsFromPostgres_withoutTouchingRedis() {
        when(eventStore.find("e")).thenReturn(Optional.of(active(10, 5)));

        EventDetails result = withFallback().getEventDetails("e");

        assertThat(result.getMaxPrizes()).isEqualTo(10);
        verifyNoInteractions(redisJsonService);
    }

    @Test
    void getEventDetails_fallsBackToRedisAndBackfillsPostgres_onPostgresMiss() {
        EventDetails fromRedis = active(10, 5);
        when(eventStore.find("e")).thenReturn(Optional.empty());
        when(redisJsonService.get("event:e", EventDetails.class)).thenReturn(fromRedis);

        EventDetails result = withFallback().getEventDetails("e");

        assertThat(result).isSameAs(fromRedis);
        verify(eventStore).save("e", fromRedis);   // lazy read-through backfill
    }

    @Test
    void getEventDetails_fansAPre450EventLevelClaimWindowOntoItsCurrencies() {
        // The window is per currency as of 4.5.0, but Redis still holds events that stored one
        // event-level pair. Without the fan-out the backfilled event would have no window at all
        // and every claim on a live event would start failing at the deploy.
        Instant claimStart = Instant.parse("2026-03-02T14:00:00Z");
        Instant claimEnd = Instant.parse("2026-03-06T22:30:00Z");
        EventDetails legacy = active(10, 5);
        legacy.setLegacyPrizeClaimStartDate(claimStart);
        legacy.setLegacyPrizeClaimEndDate(claimEnd);
        legacy.setCurrencies(new java.util.LinkedHashMap<>(
            Map.of("USD", new EventDetails.CurrencyDetails())));
        when(eventStore.find("legacy")).thenReturn(Optional.empty());
        when(redisJsonService.get("event:legacy", EventDetails.class)).thenReturn(legacy);

        EventDetails result = withFallback().getEventDetails("legacy");

        PrizeClaimWindows.Window window = PrizeClaimWindows.forCurrency(result, "USD");
        assertThat(window.isConfigured()).isTrue();
        assertThat(window.start()).isEqualTo(claimStart);
        assertThat(window.end()).isEqualTo(claimEnd);
        // The backfill must persist the fanned-out window, not the empty currency.
        verify(eventStore).save("legacy", legacy);
    }

    @Test
    void getEventDetails_throwsWhenNullName() {
        assertThatThrownBy(() -> withFallback().getEventDetails(null))
            .isInstanceOf(InvalidEventException.class)
            .hasMessage("No event name found in request");
    }

    @Test
    void getEventDetails_throwsWhenMissingEverywhere() {
        when(eventStore.find("gone")).thenReturn(Optional.empty());
        when(redisJsonService.get("event:gone", EventDetails.class)).thenReturn(null);

        assertThatThrownBy(() -> withFallback().getEventDetails("gone"))
            .isInstanceOf(InvalidEventException.class)
            .hasMessage("no event details found for event: gone");
    }

    @Test
    void getEventDetails_throwsWhenRedisParsingFails() {
        when(eventStore.find("bad")).thenReturn(Optional.empty());
        when(redisJsonService.get("event:bad", EventDetails.class))
            .thenThrow(new RuntimeException("bad json"));

        assertThatThrownBy(() -> withFallback().getEventDetails("bad"))
            .isInstanceOf(InvalidEventException.class)
            .hasMessageContaining("Error parsing event details JSON from Redis");
    }

    @Test
    void getEventDetails_withFallbackOff_doesNotConsultRedis() {
        when(eventStore.find("e")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> withoutFallback().getEventDetails("e"))
            .isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(redisJsonService);
    }

    // --- getValidatedEventDetails (validation logic unchanged; source is Postgres) ---

    @Test
    void validate_passesForAnActiveEvent() {
        when(eventStore.find("e")).thenReturn(Optional.of(active(10, 5)));
        assertThat(withFallback().getValidatedEventDetails("e").getClaimedPrizes()).isEqualTo(5);
    }

    @Test
    void validate_invalidWhenDatesUnset() {
        when(eventStore.find("e")).thenReturn(Optional.of(new EventDetails(10, 0, null, null, "UTC")));
        assertStatus("e", "Event start or end date is not set", EventUtils.EventStatus.INVALID);
    }

    @Test
    void validate_upcomingWhenNotStarted() {
        Instant now = Instant.now();
        when(eventStore.find("e")).thenReturn(Optional.of(
            new EventDetails(10, 0, now.plusSeconds(3600), now.plusSeconds(7200), "UTC")));
        assertStatus("e", "Event has not started yet", EventUtils.EventStatus.UPCOMING);
    }

    @Test
    void validate_endedWhenOver() {
        Instant now = Instant.now();
        when(eventStore.find("e")).thenReturn(Optional.of(
            new EventDetails(10, 0, now.minusSeconds(7200), now.minusSeconds(3600), "UTC")));
        assertStatus("e", "Event has ended", EventUtils.EventStatus.ENDED);
    }

    @Test
    void validate_exhaustedWhenAllClaimed() {
        when(eventStore.find("e")).thenReturn(Optional.of(active(10, 10)));
        assertStatus("e", "All prizes have been claimed", EventUtils.EventStatus.EXHAUSTED);
    }

    @Test
    void validate_prizelessEventIsNotExhausted() {
        when(eventStore.find("e")).thenReturn(Optional.of(active(0, 0)));
        assertThat(withFallback().getValidatedEventDetails("e").isPrizeless()).isTrue();
    }

    @Test
    void validate_passesWithNullPrizeCounts() {
        when(eventStore.find("e")).thenReturn(Optional.of(active(null, null)));
        assertThat(withFallback().getValidatedEventDetails("e").getMaxPrizes()).isNull();
    }

    private void assertStatus(String name, String message, EventUtils.EventStatus status) {
        assertThatThrownBy(() -> withFallback().getValidatedEventDetails(name))
            .isInstanceOf(InvalidEventException.class)
            .hasMessage(message)
            .satisfies(e -> assertThat(((InvalidEventException) e).getEventStatus()).isEqualTo(status));
    }

    // --- claimPrize (atomic) ---

    @Test
    void claimPrize_incrementsAtomicallyAndMirrorsToRedis() {
        when(eventStore.find("e"))
            .thenReturn(Optional.of(active(10, 3)))   // validation read
            .thenReturn(Optional.of(active(10, 4)));  // post-increment re-read
        when(eventStore.incrementClaimed("e")).thenReturn(true);

        EventDetails result = withFallback().claimPrize("e");

        assertThat(result.getClaimedPrizes()).isEqualTo(4);
        verify(eventStore).incrementClaimed("e");
        verify(redisJsonService).set(eq("event:e"), any(EventDetails.class));   // dual-write mirror
    }

    @Test
    void claimPrize_throwsExhaustedWhenAConcurrentClaimWon() {
        // Passes validation (9<10) but the atomic increment finds it exhausted (0 rows).
        when(eventStore.find("e")).thenReturn(Optional.of(active(10, 9)));
        when(eventStore.incrementClaimed("e")).thenReturn(false);

        assertThatThrownBy(() -> withFallback().claimPrize("e"))
            .isInstanceOf(InvalidEventException.class)
            .satisfies(e -> assertThat(((InvalidEventException) e).getEventStatus())
                .isEqualTo(EventUtils.EventStatus.EXHAUSTED));
    }

    @Test
    void claimPrize_doesNotIncrementWhenValidationFails() {
        when(eventStore.find("e")).thenReturn(Optional.of(active(10, 10)));   // already exhausted

        assertThatThrownBy(() -> withFallback().claimPrize("e"))
            .isInstanceOf(InvalidEventException.class);
        verify(eventStore, never()).incrementClaimed(any());
        verify(redisJsonService, never()).set(any(), any());
    }

    // --- list / exists / save / delete ---

    @Test
    void listEventNames_unionsPostgresAndRedisDeduped() {
        when(eventStore.names()).thenReturn(List.of("a", "b"));
        when(redisJsonService.keys("event:*")).thenReturn(Set.of("event:b", "event:c"));

        assertThat(withFallback().listEventNames()).containsExactly("a", "b", "c");
    }

    @Test
    void eventExists_checksPostgresThenRedis() {
        when(eventStore.exists("a")).thenReturn(true);
        assertThat(withFallback().eventExists("a")).isTrue();

        when(eventStore.exists("b")).thenReturn(false);
        when(redisJsonService.hasKey("event:b")).thenReturn(true);
        assertThat(withFallback().eventExists("b")).isTrue();

        when(eventStore.exists("c")).thenReturn(false);
        when(redisJsonService.hasKey("event:c")).thenReturn(false);
        assertThat(withFallback().eventExists("c")).isFalse();
    }

    @Test
    void saveEventDetails_dualWritesToPostgresAndRedis() {
        EventDetails details = active(10, 0);
        withFallback().saveEventDetails("e", details);

        verify(eventStore).save("e", details);
        verify(redisJsonService).set("event:e", details);
    }

    @Test
    void saveEventDetails_withFallbackOff_writesOnlyPostgres() {
        EventDetails details = active(10, 0);
        withoutFallback().saveEventDetails("e", details);

        verify(eventStore).save("e", details);
        verifyNoInteractions(redisJsonService);
    }

    @Test
    void deleteEvent_dualDeletes() {
        withFallback().deleteEvent("e");

        verify(eventStore).delete("e");
        verify(redisJsonService).delete("event:e");
    }
}
