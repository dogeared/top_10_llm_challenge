package dev.dogeared.service;

import dev.dogeared.event.EventStore;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.EventDetails;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Instant;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Fills the small remaining gaps in EventServiceTest: the Redis-fallback-off
 * variants of delete/exists, the null/blank input guards, the best-effort
 * catch blocks around the Redis dual-write/delete during the Postgres
 * transition, the HttpServletRequest overload of getValidatedEventDetails,
 * and the claimPrize post-increment-read-miss fallback.
 */
@ExtendWith(MockitoExtension.class)
class EventServiceGapTest {

    @Mock
    private EventStore eventStore;

    @Mock
    private RedisJsonService redisJsonService;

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

    // --- getValidatedEventDetails(HttpServletRequest) overload ---

    @Test
    void getValidatedEventDetails_withRequest_derivesEventNameAndValidates() {
        HttpServletRequest request = mock(HttpServletRequest.class);
        lenient().when(request.getServerName()).thenReturn("myevent.example.com");
        when(eventStore.find("myevent")).thenReturn(Optional.of(active(10, 5)));

        EventDetails result = withFallback().getValidatedEventDetails(request);

        assertThat(result.getClaimedPrizes()).isEqualTo(5);
    }

    // --- eventExists ---

    @Test
    void eventExists_returnsFalse_forNullOrBlankName() {
        EventService service = withFallback();

        assertThat(service.eventExists(null)).isFalse();
        assertThat(service.eventExists("")).isFalse();
        assertThat(service.eventExists("   ")).isFalse();
        verifyNoInteractions(eventStore);
        verifyNoInteractions(redisJsonService);
    }

    @Test
    void eventExists_withFallbackOff_returnsFalse_withoutConsultingRedis() {
        when(eventStore.exists("e")).thenReturn(false);

        assertThat(withoutFallback().eventExists("e")).isFalse();
        verifyNoInteractions(redisJsonService);
    }

    // --- saveEventDetails guards ---

    @Test
    void saveEventDetails_throwsForNullName() {
        EventDetails details = active(10, 0);
        assertThatThrownBy(() -> withFallback().saveEventDetails(null, details))
            .isInstanceOf(InvalidEventException.class)
            .hasMessage("Event name is required");
        verifyNoInteractions(eventStore);
    }

    @Test
    void saveEventDetails_throwsForBlankName() {
        EventDetails details = active(10, 0);
        assertThatThrownBy(() -> withFallback().saveEventDetails("   ", details))
            .isInstanceOf(InvalidEventException.class)
            .hasMessage("Event name is required");
        verifyNoInteractions(eventStore);
    }

    @Test
    void saveEventDetails_logsAndSwallows_whenRedisMirrorWriteFails() {
        EventDetails details = active(10, 0);
        doThrow(new RuntimeException("redis down")).when(redisJsonService).set(eq("event:e"), any());

        // Must not throw even though the Redis mirror write failed - Postgres already succeeded.
        withFallback().saveEventDetails("e", details);

        verify(eventStore).save("e", details);
    }

    // --- deleteEvent guards ---

    @Test
    void deleteEvent_throwsForNullOrBlankName() {
        EventService service = withFallback();

        assertThatThrownBy(() -> service.deleteEvent(null)).isInstanceOf(InvalidEventException.class);
        assertThatThrownBy(() -> service.deleteEvent("  ")).isInstanceOf(InvalidEventException.class);
        verifyNoInteractions(eventStore);
    }

    @Test
    void deleteEvent_withFallbackOff_doesNotTouchRedis() {
        withoutFallback().deleteEvent("e");

        verify(eventStore).delete("e");
        verifyNoInteractions(redisJsonService);
    }

    @Test
    void deleteEvent_logsAndSwallows_whenRedisDeleteFails() {
        doThrow(new RuntimeException("redis down")).when(redisJsonService).delete("event:e");

        // Postgres delete already happened; a Redis-side failure must not propagate.
        withFallback().deleteEvent("e");

        verify(eventStore).delete("e");
        verify(redisJsonService).delete("event:e");
    }

    // --- claimPrize post-increment read miss ---

    @Test
    void claimPrize_fallsBackToValidatedDetails_whenPostIncrementReadMisses() {
        EventDetails validated = active(10, 3);
        when(eventStore.find("e"))
            .thenReturn(Optional.of(validated))   // validation read
            .thenReturn(Optional.empty());        // post-increment re-read misses
        when(eventStore.incrementClaimed("e")).thenReturn(true);

        EventDetails result = withFallback().claimPrize("e");

        assertThat(result).isSameAs(validated);
        verify(redisJsonService).set(eq("event:e"), any(EventDetails.class));
    }

    @Test
    void claimPrize_logsAndSwallows_whenRedisMirrorWriteFails() {
        when(eventStore.find("e"))
            .thenReturn(Optional.of(active(10, 3)))
            .thenReturn(Optional.of(active(10, 4)));
        when(eventStore.incrementClaimed("e")).thenReturn(true);
        doThrow(new RuntimeException("redis down")).when(redisJsonService).set(anyString(), any());

        // Must not throw - Postgres is the source of truth and already committed.
        EventDetails result = withFallback().claimPrize("e");

        assertThat(result.getClaimedPrizes()).isEqualTo(4);
    }
}
