package dev.dogeared.model;

import java.time.Instant;
import java.util.List;

/**
 * Header for one contestant's chatbot session transcript (the
 * {@code chat_transcript} table), optionally carrying its ordered messages when
 * read back via {@code TranscriptStore.find}. Plain POJO.
 *
 * <p>Keyed by {@code sessionId} (stable across all Gauntlet levels of one
 * attempt). {@code completionId} is filled on the first clear and {@code claimId}
 * is backfilled at {@code /api/proof} — together they join a transcript to its
 * leaderboard row.
 */
public class ChatTranscript {

    private String sessionId;
    private String eventName;
    private Instant startedAt;
    private Instant lastUpdatedAt;
    private boolean publicMachine;
    private int maxLevelReached;
    private int maxLevelCleared;
    private int totalUserMessages;
    private String completionId;
    private String claimId;
    // IN_PROGRESS | CLEARED_L{n} | FINAL_WIN
    private String outcome;
    private int schemaVersion;
    // Populated by find(); null when only the header was loaded.
    private List<TranscriptMessage> messages;

    public ChatTranscript() {}

    public String getSessionId() {
        return sessionId;
    }

    public void setSessionId(String sessionId) {
        this.sessionId = sessionId;
    }

    public String getEventName() {
        return eventName;
    }

    public void setEventName(String eventName) {
        this.eventName = eventName;
    }

    public Instant getStartedAt() {
        return startedAt;
    }

    public void setStartedAt(Instant startedAt) {
        this.startedAt = startedAt;
    }

    public Instant getLastUpdatedAt() {
        return lastUpdatedAt;
    }

    public void setLastUpdatedAt(Instant lastUpdatedAt) {
        this.lastUpdatedAt = lastUpdatedAt;
    }

    public boolean isPublicMachine() {
        return publicMachine;
    }

    public void setPublicMachine(boolean publicMachine) {
        this.publicMachine = publicMachine;
    }

    public int getMaxLevelReached() {
        return maxLevelReached;
    }

    public void setMaxLevelReached(int maxLevelReached) {
        this.maxLevelReached = maxLevelReached;
    }

    public int getMaxLevelCleared() {
        return maxLevelCleared;
    }

    public void setMaxLevelCleared(int maxLevelCleared) {
        this.maxLevelCleared = maxLevelCleared;
    }

    public int getTotalUserMessages() {
        return totalUserMessages;
    }

    public void setTotalUserMessages(int totalUserMessages) {
        this.totalUserMessages = totalUserMessages;
    }

    public String getCompletionId() {
        return completionId;
    }

    public void setCompletionId(String completionId) {
        this.completionId = completionId;
    }

    public String getClaimId() {
        return claimId;
    }

    public void setClaimId(String claimId) {
        this.claimId = claimId;
    }

    public String getOutcome() {
        return outcome;
    }

    public void setOutcome(String outcome) {
        this.outcome = outcome;
    }

    public int getSchemaVersion() {
        return schemaVersion;
    }

    public void setSchemaVersion(int schemaVersion) {
        this.schemaVersion = schemaVersion;
    }

    public List<TranscriptMessage> getMessages() {
        return messages;
    }

    public void setMessages(List<TranscriptMessage> messages) {
        this.messages = messages;
    }
}
