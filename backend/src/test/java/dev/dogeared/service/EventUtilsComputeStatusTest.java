package dev.dogeared.service;

import dev.dogeared.model.EventDetails;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EventUtilsComputeStatusTest {

    private static EventDetails event(Instant start, Instant end) {
        EventDetails ev = new EventDetails();
        ev.setStartDate(start);
        ev.setEndDate(end);
        return ev;
    }

    @Test
    void active_when_now_is_inside_window() {
        EventDetails ev = event(Instant.now().minusSeconds(60), Instant.now().plusSeconds(60));
        assertEquals(EventUtils.EventStatus.ACTIVE, EventUtils.computeStatus(ev));
    }

    @Test
    void upcoming_when_start_is_in_future() {
        EventDetails ev = event(Instant.now().plusSeconds(3600), Instant.now().plusSeconds(7200));
        assertEquals(EventUtils.EventStatus.UPCOMING, EventUtils.computeStatus(ev));
    }

    @Test
    void ended_when_end_is_in_past() {
        EventDetails ev = event(Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600));
        assertEquals(EventUtils.EventStatus.ENDED, EventUtils.computeStatus(ev));
    }

    @Test
    void exhausted_when_within_window_but_claimed_equals_max() {
        EventDetails ev = event(Instant.now().minusSeconds(60), Instant.now().plusSeconds(60));
        ev.setMaxPrizes(10);
        ev.setClaimedPrizes(10);
        assertEquals(EventUtils.EventStatus.EXHAUSTED, EventUtils.computeStatus(ev));
    }

    @Test
    void active_when_within_window_and_prizes_remaining() {
        EventDetails ev = event(Instant.now().minusSeconds(60), Instant.now().plusSeconds(60));
        ev.setMaxPrizes(10);
        ev.setClaimedPrizes(5);
        assertEquals(EventUtils.EventStatus.ACTIVE, EventUtils.computeStatus(ev));
    }

    @Test
    void ended_outranks_exhausted_when_both_apply() {
        // If the event ended AND prizes are exhausted, ENDED wins — the date
        // window is the more user-meaningful reason. Mirrors the order of
        // checks in EventService.getValidatedEventDetails.
        EventDetails ev = event(Instant.now().minusSeconds(7200), Instant.now().minusSeconds(3600));
        ev.setMaxPrizes(10);
        ev.setClaimedPrizes(10);
        assertEquals(EventUtils.EventStatus.ENDED, EventUtils.computeStatus(ev));
    }

    @Test
    void invalid_when_event_is_null() {
        assertEquals(EventUtils.EventStatus.INVALID, EventUtils.computeStatus(null));
    }

    @Test
    void invalid_when_dates_missing() {
        EventDetails ev = new EventDetails();
        assertEquals(EventUtils.EventStatus.INVALID, EventUtils.computeStatus(ev));
    }

    @Test
    void active_when_zero_prizes_configured_because_the_event_is_prizeless() {
        // 0 >= 0 would read as exhausted, but a zero-prize event is played for fun.
        EventDetails ev = event(Instant.now().minusSeconds(60), Instant.now().plusSeconds(60));
        ev.setMaxPrizes(0);
        ev.setClaimedPrizes(0);
        assertEquals(EventUtils.EventStatus.ACTIVE, EventUtils.computeStatus(ev));
    }
}
