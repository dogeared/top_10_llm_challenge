package dev.dogeared.challenge.chatbot;

import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EventService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.MockedStatic;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ChatbotControllerAdvanceTest {

    @Mock
    private ChatbotService chatbotService;

    @Mock
    private EventService eventService;

    @Mock
    private HttpServletRequest request;

    private ChatbotController controller;

    private static final String EVENT = "wc-dry-run";

    @BeforeEach
    void setUp() {
        controller = new ChatbotController(chatbotService, eventService);
    }

    private static ChatResponse sampleResponse(String sessionId) {
        // Minimal advance response; the controller returns whatever the service
        // hands back verbatim, so the exact contents don't matter here.
        return new ChatResponse(sessionId, "Level 2 unlocked.", null, null, null, null, null, null, null);
    }

    @Test
    void advance_validates_event_first_and_never_calls_service_when_invalid() {
        // Mirrors chat's ordering guarantee: getValidatedEventDetails runs BEFORE
        // any handoff, so an ENDED event never reaches ChatbotService.advance.
        // No MockedStatic here — getEventName is unreachable once validation throws.
        when(eventService.getValidatedEventDetails(request))
            .thenThrow(new dev.dogeared.exception.InvalidEventException(
                "Event has ended",
                dev.dogeared.service.EventUtils.EventStatus.ENDED,
                new EventDetails()
            ));

        org.junit.jupiter.api.Assertions.assertThrows(
            dev.dogeared.exception.InvalidEventException.class,
            () -> controller.advance(request, new ChatRequest("sess-1", null))
        );
        org.mockito.Mockito.verifyNoInteractions(chatbotService);
    }

    @Test
    void advance_passes_provided_sessionId_through_to_service() {
        ChatResponse response = sampleResponse("sess-1");
        when(chatbotService.advance("sess-1", EVENT)).thenReturn(response);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            ResponseEntity<ChatResponse> resp =
                controller.advance(request, new ChatRequest("sess-1", null));

            assertEquals(HttpStatus.OK, resp.getStatusCode());
            assertSame(response, resp.getBody(), "controller returns the service response verbatim");
            verify(chatbotService).advance("sess-1", EVENT);
        }
    }

    @Test
    void advance_mints_uuid_sessionId_when_none_provided() {
        ChatResponse response = sampleResponse("minted");
        when(chatbotService.advance(anyString(), eq(EVENT))).thenReturn(response);

        try (MockedStatic<dev.dogeared.service.EventUtils> mocked =
                 mockStatic(dev.dogeared.service.EventUtils.class, org.mockito.Mockito.CALLS_REAL_METHODS)) {
            mocked.when(() -> dev.dogeared.service.EventUtils.getEventName(request)).thenReturn(EVENT);

            ResponseEntity<ChatResponse> resp =
                controller.advance(request, new ChatRequest(null, null));

            assertEquals(HttpStatus.OK, resp.getStatusCode());
            assertSame(response, resp.getBody());

            ArgumentCaptor<String> sessionIdCaptor = ArgumentCaptor.forClass(String.class);
            verify(chatbotService).advance(sessionIdCaptor.capture(), eq(EVENT));
            String minted = sessionIdCaptor.getValue();
            assertNotNull(minted, "a session id must be minted when the request omits one");
            // Must be a real UUID, not an empty string or an echoed null.
            assertDoesNotThrow(() -> UUID.fromString(minted));
        }
    }
}
