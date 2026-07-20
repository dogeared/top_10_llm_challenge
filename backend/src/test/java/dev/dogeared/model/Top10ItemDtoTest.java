package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Top10ItemDtoTest {

    @Test
    void no_args_constructor_leaves_title_null() {
        Top10ItemDto dto = new Top10ItemDto();
        assertNull(dto.getTitle());
    }

    @Test
    void all_args_constructor_populates_title() {
        Top10ItemDto dto = new Top10ItemDto("Pizza");
        assertEquals("Pizza", dto.getTitle());
    }

    @Test
    void setter_updates_title() {
        Top10ItemDto dto = new Top10ItemDto();
        dto.setTitle("Tacos");
        assertEquals("Tacos", dto.getTitle());
    }

    @Test
    void equals_isTrue_forSameReference() {
        Top10ItemDto dto = new Top10ItemDto("Pizza");
        assertTrue(dto.equals(dto));
    }

    @Test
    void equals_isFalse_forNull() {
        Top10ItemDto dto = new Top10ItemDto("Pizza");
        assertFalse(dto.equals(null));
    }

    @Test
    void equals_isFalse_forDifferentClass() {
        Top10ItemDto dto = new Top10ItemDto("Pizza");
        assertFalse(dto.equals("Pizza"));
    }

    @Test
    void equals_isTrue_forSameTitle() {
        Top10ItemDto a = new Top10ItemDto("Pizza");
        Top10ItemDto b = new Top10ItemDto("Pizza");
        assertTrue(a.equals(b));
    }

    @Test
    void equals_isFalse_forDifferentTitle() {
        Top10ItemDto a = new Top10ItemDto("Pizza");
        Top10ItemDto b = new Top10ItemDto("Tacos");
        assertFalse(a.equals(b));
    }

    @Test
    void hashCode_isConsistentWithEquals() {
        Top10ItemDto a = new Top10ItemDto("Pizza");
        Top10ItemDto b = new Top10ItemDto("Pizza");
        assertEquals(a.hashCode(), b.hashCode());
    }
}
