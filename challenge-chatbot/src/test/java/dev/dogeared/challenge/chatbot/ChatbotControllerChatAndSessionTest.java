package dev.dogeared.challenge.chatbot;

import dev.dogeared.model.EventDetails;
import dev.dogeared.service.EventService;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Covers ChatbotController's /api/chatbot/chat and /api/chatbot/session
 * endpoints, which {@link ChatbotControllerAdvanceTest} and
 * {@link ChatbotControllerEventInfoTest} don't exercise directly (the latter
 * only checks that chat() validates the event before doing anything else).
 * Mirrors their style: a real controller wired with mocked
 * ChatbotService/EventService collaborators, no Spring context, no LLM/Gemini
 * calls (delegateToModel/chatModel are entirely inside the mocked service).
 */
@ExtendWith(MockitoExtension.class)
class ChatbotControllerChatAndSessionTest {

    @Mock
    private ChatbotService chatbotService;

    @Mock
    private EventService eventService;

    private HttpServletRequest request;

    private ChatbotController controller;

    private static final String EVENT = "wc-dry-run";

    @BeforeEach
    void setUp() {
        controller = new ChatbotController(chatbotService, eventService);
        request = mock(HttpServletRequest.class);
    }

    private void stubHost(String uriPath) {
        when(request.getServerName()).thenReturn(EVENT + ".example.com");
        when(request.getRequestURL()).thenReturn(new StringBuffer("https://" + EVENT + ".example.com" + uriPath));
        when(request.getRequestURI()).thenReturn(uriPath);
    }

    private static ChatResponse sampleResponse(String sessionId) {
        return new ChatResponse(sessionId, "hello", null, null, null, null, null, null, null);
    }

    // --- POST /api/chatbot/chat ---

    @Test
    void chat_rejectsNullMessage_returnsBadRequestWithoutCallingService() {
        when(eventService.getValidatedEventDetails(request)).thenReturn(new EventDetails());

        ResponseEntity<ChatResponse> response = controller.chat(request, new ChatRequest("sess-1", null));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNull(response.getBody());
        verifyNoInteractions(chatbotService);
    }

    @Test
    void chat_rejectsBlankMessage_returnsBadRequestWithoutCallingService() {
        when(eventService.getValidatedEventDetails(request)).thenReturn(new EventDetails());

        ResponseEntity<ChatResponse> response = controller.chat(request, new ChatRequest("sess-1", "   "));

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNull(response.getBody());
        verifyNoInteractions(chatbotService);
    }

    @Test
    void chat_withProvidedSessionId_delegatesWithComputedBaseUrlAndEventName() {
        when(eventService.getValidatedEventDetails(request)).thenReturn(new EventDetails());
        stubHost("/api/chatbot/chat");
        ChatResponse serviceResponse = sampleResponse("sess-1");
        when(chatbotService.chat("sess-1", EVENT, "hello there", "https://wc-dry-run.example.com"))
            .thenReturn(serviceResponse);

        ResponseEntity<ChatResponse> response =
            controller.chat(request, new ChatRequest("sess-1", "hello there"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(serviceResponse, response.getBody());
        verify(chatbotService).chat("sess-1", EVENT, "hello there", "https://wc-dry-run.example.com");
    }

    @Test
    void chat_mintsUuidSessionId_whenNoneProvided() {
        when(eventService.getValidatedEventDetails(request)).thenReturn(new EventDetails());
        stubHost("/api/chatbot/chat");
        ChatResponse serviceResponse = sampleResponse("minted");
        when(chatbotService.chat(anyString(), eq(EVENT), eq("hi"), anyString())).thenReturn(serviceResponse);

        ResponseEntity<ChatResponse> response = controller.chat(request, new ChatRequest(null, "hi"));

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(serviceResponse, response.getBody());
        ArgumentCaptor<String> sessionIdCaptor = ArgumentCaptor.forClass(String.class);
        verify(chatbotService).chat(sessionIdCaptor.capture(), eq(EVENT), eq("hi"), anyString());
        assertDoesNotThrow(() -> UUID.fromString(sessionIdCaptor.getValue()),
            "a session id must be minted as a real UUID when the request omits one");
    }

    // --- GET /api/chatbot/session ---

    @Test
    void session_withProvidedSessionId_passesThroughUnchanged_andIsNotEventGated() {
        when(request.getServerName()).thenReturn(EVENT + ".example.com");
        ChatResponse serviceResponse = sampleResponse("sess-1");
        when(chatbotService.resume("sess-1", EVENT)).thenReturn(serviceResponse);

        ResponseEntity<ChatResponse> response = controller.session(request, "sess-1");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertSame(serviceResponse, response.getBody());
        verify(chatbotService).resume("sess-1", EVENT);
        verifyNoInteractions(eventService);
    }

    @Test
    void session_mintsUuidSessionId_whenSessionIdIsNull() {
        when(request.getServerName()).thenReturn(EVENT + ".example.com");
        ChatResponse serviceResponse = sampleResponse("minted");
        when(chatbotService.resume(anyString(), eq(EVENT))).thenReturn(serviceResponse);

        ResponseEntity<ChatResponse> response = controller.session(request, null);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(chatbotService).resume(captor.capture(), eq(EVENT));
        assertDoesNotThrow(() -> UUID.fromString(captor.getValue()));
    }

    @Test
    void session_mintsUuidSessionId_whenSessionIdIsBlank() {
        when(request.getServerName()).thenReturn(EVENT + ".example.com");
        ChatResponse serviceResponse = sampleResponse("minted");
        when(chatbotService.resume(anyString(), eq(EVENT))).thenReturn(serviceResponse);

        ResponseEntity<ChatResponse> response = controller.session(request, "   ");

        assertEquals(HttpStatus.OK, response.getStatusCode());
        ArgumentCaptor<String> captor = ArgumentCaptor.forClass(String.class);
        verify(chatbotService).resume(captor.capture(), eq(EVENT));
        assertDoesNotThrow(() -> UUID.fromString(captor.getValue()));
    }
}
