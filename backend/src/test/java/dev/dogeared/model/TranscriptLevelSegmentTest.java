package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TranscriptLevelSegmentTest {

    @Test
    void accessors_returnConstructorValues() {
        TranscriptViewMessage msg = new TranscriptViewMessage(1, "USER", "hi", null, false);
        TranscriptLevelSegment segment = new TranscriptLevelSegment(2, true, 1, List.of(msg));

        assertEquals(2, segment.level());
        assertTrue(segment.unlocked());
        assertEquals(1, segment.messageCount());
        assertEquals(List.of(msg), segment.messages());
    }

    @Test
    void lockedLevel_hasEmptyMessagesButNonZeroTeaserCount() {
        TranscriptLevelSegment segment = new TranscriptLevelSegment(3, false, 5, List.of());

        assertEquals(3, segment.level());
        assertEquals(false, segment.unlocked());
        assertEquals(5, segment.messageCount());
        assertTrue(segment.messages().isEmpty());
    }

    @Test
    void equalsAndHashCode_followRecordSemantics() {
        TranscriptLevelSegment a = new TranscriptLevelSegment(1, true, 0, List.of());
        TranscriptLevelSegment b = new TranscriptLevelSegment(1, true, 0, List.of());
        TranscriptLevelSegment c = new TranscriptLevelSegment(2, true, 0, List.of());

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }
}
