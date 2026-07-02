package dev.dogeared.service;

import dev.dogeared.model.ChatTranscript;
import dev.dogeared.model.TranscriptMessage;
import dev.dogeared.model.TranscriptStats;

import java.util.List;
import java.util.Optional;

/**
 * Durable store for contestant chat transcripts. The only implementation is
 * {@code JdbcTranscriptStore} (Postgres); it exists as a bean ONLY when
 * {@code application.transcripts.enabled=true}, so callers reach it through an
 * {@code ObjectProvider} and no-op when absent (see {@link TranscriptService}).
 */
public interface TranscriptStore {

    /**
     * Upsert the transcript header and append this turn's messages atomically.
     * The store assigns each message's {@code seq} (current max + 1) and enforces
     * the per-session message cap.
     */
    void appendTurn(ChatTranscript header, List<TranscriptMessage> newMessages);

    /** Backfill the claim id onto the transcript for the given completion id (join key for the leaderboard). */
    void stampClaim(String completionId, String claimId);

    /** Full transcript (header + ordered messages) for a session, if present. */
    Optional<ChatTranscript> find(String sessionId);

    /**
     * Full transcript for the session that a given claim was backfilled onto
     * (leaderboard join), scoped to the event so a claimId from one event can't
     * be read under another event's exposure policy.
     */
    Optional<ChatTranscript> findByClaimId(String eventName, String claimId);

    /** Session ids for an event, oldest first (for export). */
    List<String> sessionIdsForEvent(String eventName);

    /** Aggregate metrics for an event's transcripts. */
    TranscriptStats statsForEvent(String eventName);
}
