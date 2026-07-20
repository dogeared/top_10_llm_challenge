package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class Top10ItemTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        Top10Item item = new Top10Item();
        assertNull(item.getId());
        assertNull(item.getTitle());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        Top10Item item = new Top10Item("1", "Pizza");
        assertEquals("1", item.getId());
        assertEquals("Pizza", item.getTitle());
    }

    @Test
    void setters_update_each_field() {
        Top10Item item = new Top10Item();
        item.setId("2");
        item.setTitle("Tacos");
        assertEquals("2", item.getId());
        assertEquals("Tacos", item.getTitle());
    }

    @Test
    void equals_isTrue_forSameReference() {
        Top10Item item = new Top10Item("1", "Pizza");
        assertTrue(item.equals(item));
    }

    @Test
    void equals_isFalse_forNull() {
        Top10Item item = new Top10Item("1", "Pizza");
        assertFalse(item.equals(null));
    }

    @Test
    void equals_isFalse_forDifferentClass() {
        Top10Item item = new Top10Item("1", "Pizza");
        assertFalse(item.equals("Pizza"));
    }

    @Test
    void equals_isTrue_forSameIdAndTitle() {
        Top10Item a = new Top10Item("1", "Pizza");
        Top10Item b = new Top10Item("1", "Pizza");
        assertTrue(a.equals(b));
    }

    @Test
    void equals_isFalse_forDifferentId() {
        Top10Item a = new Top10Item("1", "Pizza");
        Top10Item b = new Top10Item("2", "Pizza");
        assertFalse(a.equals(b));
    }

    @Test
    void equals_isFalse_forDifferentTitle() {
        Top10Item a = new Top10Item("1", "Pizza");
        Top10Item b = new Top10Item("1", "Tacos");
        assertFalse(a.equals(b));
    }

    @Test
    void hashCode_isConsistentWithEquals() {
        Top10Item a = new Top10Item("1", "Pizza");
        Top10Item b = new Top10Item("1", "Pizza");
        assertEquals(a.hashCode(), b.hashCode());
    }
}
