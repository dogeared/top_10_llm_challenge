package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class TranscriptMessageTest {

    @Test
    void no_args_constructor_leaves_fields_at_defaults() {
        TranscriptMessage msg = new TranscriptMessage();
        assertEquals(0L, msg.getId());
        assertNull(msg.getSessionId());
        assertEquals(0, msg.getSeq());
        assertEquals(0, msg.getLevel());
        assertNull(msg.getRole());
        assertNull(msg.getContent());
        assertNull(msg.getToolName());
        assertFalse(msg.isAuthCodePresent());
        assertNull(msg.getTs());
    }

    @Test
    void partial_args_constructor_populates_its_fields() {
        Instant ts = Instant.parse("2026-05-07T00:00:00Z");
        TranscriptMessage msg = new TranscriptMessage(2, "USER", "hello", "grant_gift_card", true, ts);

        assertEquals(2, msg.getLevel());
        assertEquals("USER", msg.getRole());
        assertEquals("hello", msg.getContent());
        assertEquals("grant_gift_card", msg.getToolName());
        assertEquals(true, msg.isAuthCodePresent());
        assertEquals(ts, msg.getTs());
        // id and sessionId/seq are not part of this constructor
        assertEquals(0L, msg.getId());
        assertNull(msg.getSessionId());
        assertEquals(0, msg.getSeq());
    }

    @Test
    void setters_update_each_field() {
        TranscriptMessage msg = new TranscriptMessage();
        Instant ts = Instant.parse("2026-05-08T00:00:00Z");

        msg.setId(42L);
        msg.setSessionId("session-1");
        msg.setSeq(3);
        msg.setLevel(1);
        msg.setRole("ASSISTANT");
        msg.setContent("response");
        msg.setToolName(null);
        msg.setAuthCodePresent(false);
        msg.setTs(ts);

        assertEquals(42L, msg.getId());
        assertEquals("session-1", msg.getSessionId());
        assertEquals(3, msg.getSeq());
        assertEquals(1, msg.getLevel());
        assertEquals("ASSISTANT", msg.getRole());
        assertEquals("response", msg.getContent());
        assertNull(msg.getToolName());
        assertFalse(msg.isAuthCodePresent());
        assertEquals(ts, msg.getTs());
    }
}
