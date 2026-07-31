package dev.dogeared.service;

import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptStats;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.beans.factory.ObjectProvider;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * TranscriptService is a thin best-effort facade over an optional
 * {@link TranscriptStore} bean (present only when transcript capture is
 * enabled). Every write path must never throw, and every read path must
 * degrade to an empty/null result when the store bean is absent.
 */
@ExtendWith(MockitoExtension.class)
class TranscriptServiceTest {

    @Mock
    private ObjectProvider<TranscriptStore> storeProvider;

    @Mock
    private TranscriptStore store;

    private TranscriptService transcriptService;

    @BeforeEach
    void setUp() {
        transcriptService = new TranscriptService(storeProvider);
    }

    // --- isEnabled ---

    @Test
    void isEnabled_true_whenStoreBeanPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        assertTrue(transcriptService.isEnabled());
    }

    @Test
    void isEnabled_false_whenStoreBeanAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);
        assertFalse(transcriptService.isEnabled());
    }

    // --- appendTurn ---

    @Test
    void appendTurn_isNoOp_whenStoreAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);

        assertDoesNotThrow(() -> transcriptService.appendTurn(new ChatTranscript(), List.of()));
    }

    @Test
    void appendTurn_delegatesToStore_whenPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        ChatTranscript header = new ChatTranscript();
        header.setSessionId("session-1");
        List<TranscriptMessage> messages = List.of(new TranscriptMessage());

        transcriptService.appendTurn(header, messages);

        verify(store).appendTurn(header, messages);
    }

    @Test
    void appendTurn_swallowsStoreFailure() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        ChatTranscript header = new ChatTranscript();
        header.setSessionId("session-2");
        doThrow(new RuntimeException("db down")).when(store).appendTurn(any(), anyList());

        assertDoesNotThrow(() -> transcriptService.appendTurn(header, List.of()));
        verify(store, times(1)).appendTurn(any(), anyList());
    }

    @Test
    void appendTurn_swallowsStoreFailure_whenHeaderIsNull() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        doThrow(new RuntimeException("db down")).when(store).appendTurn(any(), anyList());

        // header==null exercises the null-safe sessionId logging branch in the catch block.
        assertDoesNotThrow(() -> transcriptService.appendTurn(null, List.of()));
    }

    // --- stampClaim ---

    @Test
    void stampClaim_isNoOp_whenStoreAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);

        assertDoesNotThrow(() -> transcriptService.stampClaim("completion-1", "claim-1"));
    }

    @Test
    void stampClaim_isNoOp_whenCompletionIdIsNull() {
        when(storeProvider.getIfAvailable()).thenReturn(store);

        transcriptService.stampClaim(null, "claim-1");

        verify(store, never()).stampClaim(any(), any());
    }

    @Test
    void stampClaim_delegatesToStore_whenPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);

        transcriptService.stampClaim("completion-1", "claim-1");

        verify(store).stampClaim("completion-1", "claim-1");
    }

    @Test
    void stampClaim_swallowsStoreFailure() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        doThrow(new RuntimeException("db down")).when(store).stampClaim("completion-1", "claim-1");

        assertDoesNotThrow(() -> transcriptService.stampClaim("completion-1", "claim-1"));
    }

    // --- find ---

    @Test
    void find_returnsEmpty_whenStoreAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);

        assertEquals(Optional.empty(), transcriptService.find("session-1"));
    }

    @Test
    void find_delegatesToStore_whenPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        ChatTranscript transcript = new ChatTranscript();
        when(store.find("session-1")).thenReturn(Optional.of(transcript));

        assertSame(transcript, transcriptService.find("session-1").orElseThrow());
    }

    // --- findByClaimId ---

    @Test
    void findByClaimId_returnsEmpty_whenStoreAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);

        assertEquals(Optional.empty(), transcriptService.findByClaimId("evt", "claim-1"));
    }

    @Test
    void findByClaimId_delegatesToStore_whenPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        ChatTranscript transcript = new ChatTranscript();
        when(store.findByClaimId("evt", "claim-1")).thenReturn(Optional.of(transcript));

        assertSame(transcript, transcriptService.findByClaimId("evt", "claim-1").orElseThrow());
    }

    // --- sessionIdsForEvent ---

    @Test
    void sessionIdsForEvent_returnsEmptyList_whenStoreAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);

        assertEquals(List.of(), transcriptService.sessionIdsForEvent("evt"));
    }

    @Test
    void sessionIdsForEvent_delegatesToStore_whenPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        when(store.sessionIdsForEvent("evt")).thenReturn(List.of("s1", "s2"));

        assertEquals(List.of("s1", "s2"), transcriptService.sessionIdsForEvent("evt"));
    }

    // --- statsForEvent ---

    @Test
    void statsForEvent_returnsNull_whenStoreAbsent() {
        when(storeProvider.getIfAvailable()).thenReturn(null);

        assertNull(transcriptService.statsForEvent("evt"));
    }

    @Test
    void statsForEvent_delegatesToStore_whenPresent() {
        when(storeProvider.getIfAvailable()).thenReturn(store);
        TranscriptStats stats = new TranscriptStats("evt", 5, Map.of(), Map.of(), 3.5);
        when(store.statsForEvent("evt")).thenReturn(stats);

        assertSame(stats, transcriptService.statsForEvent("evt"));
    }
}
