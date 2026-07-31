package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChallengeResponseTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        ChallengeResponse response = new ChallengeResponse();
        assertNull(response.getItems());
        assertNull(response.getToken());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        List<Top10Item> items = List.of(new Top10Item("1", "Pizza"));
        ChallengeResponse response = new ChallengeResponse(items, "tok-1");

        assertEquals(items, response.getItems());
        assertEquals("tok-1", response.getToken());
    }

    @Test
    void setters_update_each_field() {
        ChallengeResponse response = new ChallengeResponse();
        List<Top10Item> items = List.of(new Top10Item("2", "Tacos"));

        response.setItems(items);
        response.setToken("tok-2");

        assertEquals(items, response.getItems());
        assertEquals("tok-2", response.getToken());
    }
}
