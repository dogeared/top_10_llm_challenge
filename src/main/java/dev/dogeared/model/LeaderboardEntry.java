package dev.dogeared.model;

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
}