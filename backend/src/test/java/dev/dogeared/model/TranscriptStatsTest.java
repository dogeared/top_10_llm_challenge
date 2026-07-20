package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TranscriptStatsTest {

    @Test
    void all_args_constructor_populates_every_field() {
        Map<String, Integer> outcomeCounts = Map.of("IN_PROGRESS", 2, "FINAL_WIN", 3);
        Map<Integer, Integer> maxLevelReachedCounts = Map.of(1, 1, 4, 4);

        TranscriptStats stats = new TranscriptStats("event-1", 5, outcomeCounts, maxLevelReachedCounts, 6.5);

        assertEquals("event-1", stats.getEventName());
        assertEquals(5, stats.getTotalSessions());
        assertEquals(outcomeCounts, stats.getOutcomeCounts());
        assertEquals(maxLevelReachedCounts, stats.getMaxLevelReachedCounts());
        assertEquals(6.5, stats.getAvgUserMessages());
    }

    @Test
    void avgUserMessages_isNull_whenNoSessions() {
        TranscriptStats stats = new TranscriptStats("event-2", 0, Map.of(), Map.of(), null);

        assertEquals("event-2", stats.getEventName());
        assertEquals(0, stats.getTotalSessions());
        assertNull(stats.getAvgUserMessages());
    }
}
