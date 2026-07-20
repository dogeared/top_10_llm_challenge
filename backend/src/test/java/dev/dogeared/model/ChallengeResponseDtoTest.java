package dev.dogeared.model;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ChallengeResponseDtoTest {

    @Test
    void no_args_constructor_leaves_fields_null() {
        ChallengeResponseDto dto = new ChallengeResponseDto();
        assertNull(dto.getItems());
        assertNull(dto.getToken());
    }

    @Test
    void all_args_constructor_populates_every_field() {
        List<String> items = List.of("Pizza", "Tacos");
        ChallengeResponseDto dto = new ChallengeResponseDto(items, "tok-1");

        assertEquals(items, dto.getItems());
        assertEquals("tok-1", dto.getToken());
    }

    @Test
    void setters_update_each_field() {
        ChallengeResponseDto dto = new ChallengeResponseDto();
        List<String> items = List.of("Sushi");

        dto.setItems(items);
        dto.setToken("tok-2");

        assertEquals(items, dto.getItems());
        assertEquals("tok-2", dto.getToken());
    }
}
