package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CacheEntryTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        CacheEntry entry = new CacheEntry();
        assertNull(entry.getOrder());
        assertNull(entry.getExpirationTime());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        List<Integer> order = Arrays.asList(1, 2, 3);
        LocalDateTime expiration = LocalDateTime.now().plusMinutes(5);

        CacheEntry entry = new CacheEntry(order, expiration);

        assertEquals(order, entry.getOrder());
        assertEquals(expiration, entry.getExpirationTime());
    }

    @Test
    void setters_update_each_field() {
        CacheEntry entry = new CacheEntry();
        List<Integer> order = Arrays.asList(4, 5);
        LocalDateTime expiration = LocalDateTime.now();

        entry.setOrder(order);
        entry.setExpirationTime(expiration);

        assertEquals(order, entry.getOrder());
        assertEquals(expiration, entry.getExpirationTime());
    }

    @Test
    void isExpired_isTrue_whenExpirationInThePast() {
        CacheEntry entry = new CacheEntry(List.of(1), LocalDateTime.now().minusMinutes(1));
        assertTrue(entry.isExpired());
    }

    @Test
    void isExpired_isFalse_whenExpirationInTheFuture() {
        CacheEntry entry = new CacheEntry(List.of(1), LocalDateTime.now().plusMinutes(5));
        assertFalse(entry.isExpired());
    }
}
