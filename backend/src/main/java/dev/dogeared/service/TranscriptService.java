package dev.dogeared.service;

import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptStats;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Optional;

/**
 * Backend facade over {@link TranscriptStore}. Always present as a bean; when
 * transcripts are disabled the store bean doesn't exist and every method is a
 * safe no-op. Write paths (used inside a live chat turn / prize proof) are
 * best-effort — a persistence failure is logged, never propagated, so it can't
 * sink a player's turn or prize.
 *
 * <p>The LangChain4j → {@link TranscriptMessage} mapping lives in the chatbot
 * module (that's where LangChain4j is on the classpath); this facade takes
 * already-mapped rows.
 */
@Service
public class TranscriptService {

    private static final Logger log = LoggerFactory.getLogger(TranscriptService.class);

    private final ObjectProvider<TranscriptStore> storeProvider;

    public TranscriptService(ObjectProvider<TranscriptStore> storeProvider) {
        this.storeProvider = storeProvider;
    }

    public boolean isEnabled() {
        return storeProvider.getIfAvailable() != null;
    }

    /** Best-effort per-turn append. Never throws. */
    public void appendTurn(ChatTranscript header, List<TranscriptMessage> newMessages) {
        TranscriptStore store = storeProvider.getIfAvailable();
        if (store == null) {
            return;
        }
        try {
            store.appendTurn(header, newMessages);
        } catch (RuntimeException e) {
            log.warn("Failed to persist transcript turn for session={}",
                header == null ? null : header.getSessionId(), e);
        }
    }

    /** Best-effort claim-id backfill (join key for the leaderboard). Never throws. */
    public void stampClaim(String completionId, String claimId) {
        TranscriptStore store = storeProvider.getIfAvailable();
        if (store == null || completionId == null) {
            return;
        }
        try {
            store.stampClaim(completionId, claimId);
        } catch (RuntimeException e) {
            log.warn("Failed to stamp claimId onto transcript for completionId={}", completionId, e);
        }
    }

    // --- read paths (admin tooling; let exceptions surface) -----------------

    public Optional<ChatTranscript> find(String sessionId) {
        TranscriptStore store = storeProvider.getIfAvailable();
        return store == null ? Optional.empty() : store.find(sessionId);
    }

    public Optional<ChatTranscript> findByClaimId(String eventName, String claimId) {
        TranscriptStore store = storeProvider.getIfAvailable();
        return store == null ? Optional.empty() : store.findByClaimId(eventName, claimId);
    }

    public List<String> sessionIdsForEvent(String eventName) {
        TranscriptStore store = storeProvider.getIfAvailable();
        return store == null ? List.of() : store.sessionIdsForEvent(eventName);
    }

    public TranscriptStats statsForEvent(String eventName) {
        TranscriptStore store = storeProvider.getIfAvailable();
        return store == null ? null : store.statsForEvent(eventName);
    }
}
