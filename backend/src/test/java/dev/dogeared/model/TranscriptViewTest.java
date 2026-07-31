package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TranscriptViewTest {

    @Test
    void accessors_returnConstructorValues() {
        TranscriptLevelSegment segment = new TranscriptLevelSegment(1, true, 2, List.of());
        TranscriptView view = new TranscriptView(
            "cool-alias", 3, 2, "CLEARED_L2", "GATED", true, List.of(segment)
        );

        assertEquals("cool-alias", view.alias());
        assertEquals(3, view.maxLevelReached());
        assertEquals(2, view.maxLevelCleared());
        assertEquals("CLEARED_L2", view.outcome());
        assertEquals("GATED", view.exposure());
        assertTrue(view.own());
        assertEquals(List.of(segment), view.segments());
    }

    @Test
    void alias_isNull_forOwnReplayView() {
        TranscriptView view = new TranscriptView(null, 1, 0, "IN_PROGRESS", "NONE", true, List.of());
        assertNull(view.alias());
        assertTrue(view.segments().isEmpty());
    }

    @Test
    void equalsAndHashCode_followRecordSemantics() {
        TranscriptView a = new TranscriptView("alias", 1, 1, "FINAL_WIN", "PUBLIC", false, List.of());
        TranscriptView b = new TranscriptView("alias", 1, 1, "FINAL_WIN", "PUBLIC", false, List.of());
        TranscriptView c = new TranscriptView("other", 1, 1, "FINAL_WIN", "PUBLIC", false, List.of());

        assertEquals(a, b);
        assertEquals(a.hashCode(), b.hashCode());
        assertNotEquals(a, c);
    }
}
