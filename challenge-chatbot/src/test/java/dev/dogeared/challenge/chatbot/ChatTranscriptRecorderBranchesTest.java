package dev.dogeared.challenge.chatbot;

import dev.dogeared.config.TranscriptProperties;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.service.TranscriptService;
import dev.langchain4j.agent.tool.ToolExecutionRequest;
import dev.langchain4j.data.message.AiMessage;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;

/**
 * Small remaining gaps in {@link ChatTranscriptRecorderTest}: recordTurn's
 * best-effort try/catch when the backing store throws, the null-messages
 * defensive branch in mapMessages, and toolCallRow's malformed-tool-call-JSON
 * catch branch (distinct from ChatTranscriptRecorderTest's happy-path
 * reason/auth-code extraction).
 */
class ChatTranscriptRecorderBranchesTest {

    private final TranscriptService transcriptService = mock(TranscriptService.class);
    private final TranscriptProperties props = new TranscriptProperties();
    private final ChatTranscriptRecorder recorder = new ChatTranscriptRecorder(transcriptService, props);

    @Test
    void recordTurn_isBestEffort_andSwallowsPersistenceFailures() {
        doThrow(new RuntimeException("store unavailable"))
            .when(transcriptService).appendTurn(any(), any());

        assertDoesNotThrow(() -> recorder.recordTurn(
            "sess-1", "ev1", false, 1, 1, 0, null, 5, null,
            List.of(dev.langchain4j.data.message.UserMessage.from("hi")), Instant.now()));
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void recordTurn_withNullMessageList_persistsHeaderWithNoRows() {
        recorder.recordTurn("sess-1", "ev1", false, 1, 1, 0, null, 5, null, null, Instant.now());

        ArgumentCaptor<List<TranscriptMessage>> rows = ArgumentCaptor.forClass((Class) List.class);
        verify(transcriptService).appendTurn(any(), rows.capture());
        assertTrue(rows.getValue().isEmpty(), "a null message list must map to zero rows, not throw");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    @Test
    void toolCallRow_withMalformedArgumentsJson_recordsCallWithoutReasonOrAuthCode() {
        ToolExecutionRequest malformed = ToolExecutionRequest.builder()
            .id("c1")
            .name("grant_gift_card")
            .arguments("{not-valid-json")
            .build();

        recorder.recordTurn("sess-1", "ev1", false, 4, 1, 0, null, 5, null,
            List.of(AiMessage.builder().toolExecutionRequests(List.of(malformed)).build()), Instant.now());

        ArgumentCaptor<List<TranscriptMessage>> rows = ArgumentCaptor.forClass((Class) List.class);
        verify(transcriptService).appendTurn(any(), rows.capture());
        TranscriptMessage toolCall = rows.getValue().stream()
            .filter(r -> "TOOL_CALL".equals(r.getRole()))
            .findFirst()
            .orElseThrow();

        assertNull(toolCall.getContent(), "unparseable tool-call arguments must not surface a reason");
        assertFalse(toolCall.isAuthCodePresent(), "unparseable arguments can't confirm an auth code was present");
        assertEquals("grant_gift_card", toolCall.getToolName());
    }
}
