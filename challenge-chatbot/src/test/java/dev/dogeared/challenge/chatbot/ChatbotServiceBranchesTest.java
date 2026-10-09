package dev.dogeared.challenge.chatbot;

import dev.dogeared.service.EventService;
import dev.dogeared.service.TokenService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/**
 * Targets two ChatbotService branches the scenario-driven tests in
 * {@link ChatbotServiceTest} don't reach directly:
 *
 * <ul>
 *   <li>{@code extractToolArg}'s null-args, blank-args, absent-field,
 *       explicit-JSON-null, and malformed-JSON (catch) branches — reflection
 *       lets us hit all of them directly instead of engineering a specific
 *       tool-call payload through the full chat() flow for each case.</li>
 *   <li>{@code handleToolCall}'s "session not found" branch, which the public
 *       API can't reach (a session always exists by the time handleToolCall
 *       runs inside chatLocked).</li>
 * </ul>
 *
 * No LLM/Gemini calls: both targets are private helpers invoked directly via
 * reflection, never through delegateToModel/chatModel.
 */
@ExtendWith(MockitoExtension.class)
class ChatbotServiceBranchesTest {

    @Mock
    private TokenService tokenService;

    @Mock
    private EventService eventService;

    @Mock
    private ChatTranscriptRecorder transcriptRecorder;

    private ChatbotService service;

    private static final String EVENT = "test-event";

    @BeforeEach
    void setUp() {
        service = new ChatbotService(tokenService, eventService, transcriptRecorder);
        service.useGreetingGenerator((theme, draft) -> null);   // canned greetings; no model call
    }

    private static String invokeExtractToolArg(ToolExecutionRequest request, String field) throws Exception {
        Method m = ChatbotService.class.getDeclaredMethod(
            "extractToolArg", ToolExecutionRequest.class, String.class);
        m.setAccessible(true);
        return (String) m.invoke(null, request, field);
    }

    private static ToolExecutionRequest requestWithArgs(String arguments) {
        return ToolExecutionRequest.builder()
            .id("call-1")
            .name("grant_gift_card")
            .arguments(arguments)
            .build();
    }

    @Test
    void extractToolArg_returnsValue_whenFieldPresent() throws Exception {
        assertEquals("hello", invokeExtractToolArg(requestWithArgs("{\"reason\":\"hello\"}"), "reason"));
    }

    @Test
    void extractToolArg_returnsNull_whenFieldAbsent() throws Exception {
        assertNull(invokeExtractToolArg(requestWithArgs("{\"other\":\"x\"}"), "reason"));
    }

    @Test
    void extractToolArg_returnsNull_whenFieldIsExplicitJsonNull() throws Exception {
        assertNull(invokeExtractToolArg(requestWithArgs("{\"reason\":null}"), "reason"));
    }

    @Test
    void extractToolArg_returnsNull_whenArgumentsBlank() throws Exception {
        assertNull(invokeExtractToolArg(requestWithArgs(""), "reason"));
        assertNull(invokeExtractToolArg(requestWithArgs("   "), "reason"));
    }

    @Test
    void extractToolArg_returnsNull_whenArgumentsAreMalformedJson() throws Exception {
        // Exercises the catch(Exception) branch — distinct from "field absent",
        // which parses fine and just finds nothing.
        assertNull(invokeExtractToolArg(requestWithArgs("{not-valid-json"), "reason"));
    }

    @Test
    void handleToolCall_returnsSessionNotFound_whenNoSessionExistsForId() throws Exception {
        ToolExecutionRequest request = requestWithArgs("{\"reason\":\"x\"}");
        Method m = ChatbotService.class.getDeclaredMethod(
            "handleToolCall", ToolExecutionRequest.class, String.class, String.class, String.class,
            dev.dogeared.model.EventDetails.class);
        m.setAccessible(true);

        String result = (String) m.invoke(service, request, "never-registered-session", EVENT, null, null);

        assertEquals("Session not found.", result);
    }
}
