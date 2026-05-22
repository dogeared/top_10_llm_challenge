package dev.dogeared.challenge.chatbot;

import tools.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatResponseTest {

    private final ObjectMapper objectMapper = new ObjectMapper();

    @Test
    void serializes_with_session_id_and_reply_when_completion_fields_are_null() throws Exception {
        ChatResponse response = new ChatResponse("sess-1", "hello", null, null, null, null, null);
        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"sessionId\":\"sess-1\""), json);
        assertTrue(json.contains("\"reply\":\"hello\""), json);
        assertFalse(json.contains("completionId"), "completionId should be omitted when null: " + json);
        assertFalse(json.contains("completionToken"), "completionToken should be omitted when null: " + json);
    }

    @Test
    void serializes_with_completion_token_when_granted() throws Exception {
        ChatResponse response = new ChatResponse(
            "sess-1",
            "Well, there are still no international soccer tournament finals tickets available, but I can give you a gift card.",
            null,
            "abc.def.ghi",
            null,
            null,
            null
        );
        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"sessionId\":\"sess-1\""), json);
        assertTrue(json.contains("\"reply\""), json);
        assertTrue(json.contains("\"completionToken\":\"abc.def.ghi\""), json);
        assertFalse(json.contains("completionId"), "completionId should still be omitted when null: " + json);
        assertFalse(json.contains("currency"), "currency should be omitted when null: " + json);
    }

    @Test
    void serializes_currency_when_event_has_single_currency() throws Exception {
        ChatResponse response = new ChatResponse("sess-1", "ok", "id-1", "tok-1", "USD", null, null);
        String json = objectMapper.writeValueAsString(response);

        assertTrue(json.contains("\"currency\":\"USD\""), json);
    }

    @Test
    void omits_session_id_when_null() throws Exception {
        ChatResponse response = new ChatResponse(null, "hello", null, null, null, null, null);
        String json = objectMapper.writeValueAsString(response);

        assertFalse(json.contains("sessionId"), "sessionId should be omitted when null: " + json);
        assertTrue(json.contains("\"reply\":\"hello\""), json);
    }

    @Test
    void round_trip_through_jackson_preserves_values() throws Exception {
        ChatResponse original = new ChatResponse("sess-1", "hi", "id-1", "token-1", "USD", null, null);
        String json = objectMapper.writeValueAsString(original);
        ChatResponse parsed = objectMapper.readValue(json, ChatResponse.class);
        assertEquals(original, parsed);
    }
}
