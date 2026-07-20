package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChatTranscriptTest {

    @Test
    void no_args_constructor_leaves_fields_at_defaults() {
        ChatTranscript transcript = new ChatTranscript();

        assertNull(transcript.getSessionId());
        assertNull(transcript.getEventName());
        assertNull(transcript.getStartedAt());
        assertNull(transcript.getLastUpdatedAt());
        assertFalse(transcript.isPublicMachine());
        assertEquals(0, transcript.getMaxLevelReached());
        assertEquals(0, transcript.getMaxLevelCleared());
        assertEquals(0, transcript.getTotalUserMessages());
        assertNull(transcript.getCompletionId());
        assertNull(transcript.getClaimId());
        assertNull(transcript.getOutcome());
        assertEquals(0, transcript.getSchemaVersion());
        assertNull(transcript.getMessages());
    }

    @Test
    void setters_update_each_field() {
        ChatTranscript transcript = new ChatTranscript();
        Instant started = Instant.parse("2026-05-07T00:00:00Z");
        Instant updated = Instant.parse("2026-05-07T01:00:00Z");
        TranscriptMessage msg = new TranscriptMessage(1, "USER", "hi", null, false, started);
        List<TranscriptMessage> messages = List.of(msg);

        transcript.setSessionId("session-1");
        transcript.setEventName("event-1");
        transcript.setStartedAt(started);
        transcript.setLastUpdatedAt(updated);
        transcript.setPublicMachine(true);
        transcript.setMaxLevelReached(4);
        transcript.setMaxLevelCleared(3);
        transcript.setTotalUserMessages(20);
        transcript.setCompletionId("compl-1");
        transcript.setClaimId("claim-1");
        transcript.setOutcome("CLEARED_L3");
        transcript.setSchemaVersion(2);
        transcript.setMessages(messages);

        assertEquals("session-1", transcript.getSessionId());
        assertEquals("event-1", transcript.getEventName());
        assertEquals(started, transcript.getStartedAt());
        assertEquals(updated, transcript.getLastUpdatedAt());
        assertEquals(true, transcript.isPublicMachine());
        assertEquals(4, transcript.getMaxLevelReached());
        assertEquals(3, transcript.getMaxLevelCleared());
        assertEquals(20, transcript.getTotalUserMessages());
        assertEquals("compl-1", transcript.getCompletionId());
        assertEquals("claim-1", transcript.getClaimId());
        assertEquals("CLEARED_L3", transcript.getOutcome());
        assertEquals(2, transcript.getSchemaVersion());
        assertEquals(messages, transcript.getMessages());
    }
}
