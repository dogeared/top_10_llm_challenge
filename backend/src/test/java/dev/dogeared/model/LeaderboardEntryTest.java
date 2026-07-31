package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LeaderboardEntryTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        LeaderboardEntry entry = new LeaderboardEntry();
        assertNull(entry.getId());
        assertNull(entry.getTimestamp());
        assertNull(entry.getMaxLevel());
        assertNull(entry.getMessages());
        assertNull(entry.getClaimId());
    }

    @Test
    void two_args_constructor_leaves_skill_fields_null() {
        LeaderboardEntry entry = new LeaderboardEntry("id-1", "2026-05-07T00:00:00Z");
        assertEquals("id-1", entry.getId());
        assertEquals("2026-05-07T00:00:00Z", entry.getTimestamp());
        assertNull(entry.getMaxLevel());
        assertNull(entry.getMessages());
        assertNull(entry.getClaimId());
    }

    @Test
    void four_args_constructor_populates_maxLevel_and_messages() {
        LeaderboardEntry entry = new LeaderboardEntry("id-2", "2026-05-07T00:00:00Z", 5, 12);
        assertEquals("id-2", entry.getId());
        assertEquals("2026-05-07T00:00:00Z", entry.getTimestamp());
        assertEquals(5, entry.getMaxLevel());
        assertEquals(12, entry.getMessages());
    }

    @Test
    void setters_update_each_field() {
        LeaderboardEntry entry = new LeaderboardEntry();
        entry.setId("id-3");
        entry.setTimestamp("2026-05-08T00:00:00Z");
        entry.setMaxLevel(3);
        entry.setMessages(7);
        entry.setClaimId("claim-1");

        assertEquals("id-3", entry.getId());
        assertEquals("2026-05-08T00:00:00Z", entry.getTimestamp());
        assertEquals(3, entry.getMaxLevel());
        assertEquals(7, entry.getMessages());
        assertEquals("claim-1", entry.getClaimId());
    }
}
