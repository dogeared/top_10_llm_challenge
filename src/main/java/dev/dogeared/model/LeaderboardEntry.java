package dev.dogeared.model;

import java.time.Instant;

public class LeaderboardEntry {

    private String completionId;
    private String timestamp;

    public LeaderboardEntry() {}

    public LeaderboardEntry(String completionId, String timestamp) {
        this.completionId = completionId;
        this.timestamp = timestamp;
    }

    public String getCompletionId() {
        return completionId;
    }

    public void setCompletionId(String completionId) {
        this.completionId = completionId;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }

    // Helper method to get timestamp as Instant for sorting
    public Instant getTimestampAsInstant() {
        try {
            return Instant.parse(timestamp);
        } catch (Exception e) {
            return Instant.MIN; // fallback for invalid timestamps
        }
    }
}