package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TranscriptViewMessageTest {

    @Test
    void accessors_returnConstructorValues() {
        TranscriptViewMessage msg = new TranscriptViewMessage(1, "TOOL_CALL", "granting", "grant_gift_card", true);

        assertEquals(1, msg.seq());
        assertEquals("TOOL_CALL", msg.role());
        assertEquals("granting", msg.content());
        assertEquals("grant_gift_card", msg.toolName());
        assertTrue(msg.pivotal());
    }

    @Test
    void nonPivotalMessage_hasNullToolNameAndFalsePivotal() {
        TranscriptViewMessage msg = new TranscriptViewMessage(2, "USER", "hi", null, false);

        assertNull(msg.toolName());
        assertFalse(msg.pivotal());
    }

    @Test
    void equalsAndHashCode_followRecordSemantics() {
        TranscriptViewMessage a = new TranscriptViewMessage(1, "USER", "hi", null, false);
        TranscriptViewMessage b = new TranscriptViewMessage(1, "USER", "hi", null, false);
        TranscriptViewMessage c = new TranscriptViewMessage(2, "USER", "hi", null, false);

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }
}
