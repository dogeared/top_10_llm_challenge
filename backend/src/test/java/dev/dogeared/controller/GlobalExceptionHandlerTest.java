package dev.dogeared.controller;

import dev.dogeared.exception.ChatbotException;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EventUtils;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.time.Instant;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void invalid_event_without_details_returns_400_and_empty_details() {
        InvalidEventException e = new InvalidEventException("event not found");

        ResponseEntity<Map<String, Object>> resp = handler.handleInvalidEventException(e);

        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        Map<String, Object> body = resp.getBody();
        assertNotNull(body);
        assertEquals(false, body.get("success"));
        assertEquals("event not found", body.get("message"));
        assertEquals(EventUtils.EventStatus.INVALID, body.get("eventStatus"));
        // No eventDetails field when the exception was constructed without details
        assertFalse(body.containsKey("eventDetails"),
            "eventDetails should be omitted when exception carries no details");
    }

    @Test
    void invalid_event_with_details_returns_400_and_serialized_details() {
        EventDetails details = new EventDetails();
        details.setMaxPrizes(10);
        details.setClaimedPrizes(3);
        details.setStartDate(Instant.parse("2026-01-01T00:00:00Z"));
        details.setEndDate(Instant.parse("2026-12-31T23:59:59Z"));
        details.setTimezone("UTC");
        details.setTermsAndConditionsUrl("https://example.com/terms");
        details.setSupportUrl("https://example.com/support");

        InvalidEventException e = new InvalidEventException(
            "event has ended", EventUtils.EventStatus.ENDED, details
        );

        ResponseEntity<Map<String, Object>> resp = handler.handleInvalidEventException(e);

        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        Map<String, Object> body = resp.getBody();
        assertNotNull(body);
        assertEquals(EventUtils.EventStatus.ENDED, body.get("eventStatus"));

        @SuppressWarnings("unchecked")
        List<String> eventDetails = (List<String>) body.get("eventDetails");
        assertNotNull(eventDetails);
        assertEquals(7, eventDetails.size());
        assertTrue(eventDetails.get(2).contains("UTC"));
        assertTrue(eventDetails.get(3).contains("10"));   // max prizes
        assertTrue(eventDetails.get(4).contains("3"));    // claimed prizes
        assertTrue(eventDetails.get(5).contains("example.com/terms"));
        assertTrue(eventDetails.get(6).contains("example.com/support"));
    }

    @Test
    void invalid_event_with_details_handles_null_optional_fields() {
        // Null timezone, null start/end dates, null terms/support URLs
        EventDetails details = new EventDetails();
        details.setMaxPrizes(5);
        details.setClaimedPrizes(0);

        InvalidEventException e = new InvalidEventException(
            "event upcoming", EventUtils.EventStatus.UPCOMING, details
        );

        ResponseEntity<Map<String, Object>> resp = handler.handleInvalidEventException(e);

        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        @SuppressWarnings("unchecked")
        List<String> eventDetails = (List<String>) resp.getBody().get("eventDetails");
        assertNotNull(eventDetails);
        assertEquals(7, eventDetails.size());
        // Null URL line should still be present, with the literal "null" string
        assertTrue(eventDetails.get(5).contains("null"));
    }

    @Test
    void verification_exception_returns_400_with_message() {
        VerificationException e = new VerificationException("invalid verifyUrl");

        ResponseEntity<Map<String, Object>> resp = handler.handleVerificationException(e);

        assertEquals(HttpStatus.BAD_REQUEST, resp.getStatusCode());
        Map<String, Object> body = resp.getBody();
        assertNotNull(body);
        assertEquals(false, body.get("success"));
        assertEquals("invalid verifyUrl", body.get("message"));
        // No eventStatus, no eventDetails on verification failures
        assertNull(body.get("eventStatus"));
        assertFalse(body.containsKey("eventDetails"));
    }

    @Test
    void chatbot_exception_returns_503_with_user_safe_message() {
        ChatbotException e = new ChatbotException(
            "Chatbot is temporarily unavailable. Please try again in a few moments."
        );

        ResponseEntity<Map<String, Object>> resp = handler.handleChatbotException(e);

        assertEquals(HttpStatus.SERVICE_UNAVAILABLE, resp.getStatusCode());
        Map<String, Object> body = resp.getBody();
        assertNotNull(body);
        assertEquals(false, body.get("success"));
        assertTrue(((String) body.get("message")).contains("temporarily unavailable"));
    }
}
