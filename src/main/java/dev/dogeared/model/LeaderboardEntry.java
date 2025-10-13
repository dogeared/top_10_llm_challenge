package dev.dogeared.model;

public class LeaderboardEntry {

    private String id;
    private String timestamp;

    public LeaderboardEntry() {}

    public LeaderboardEntry(String id, String timestamp) {
        this.id = id;
        this.timestamp = timestamp;
    }

    public String getId() {
        return id;
    }

    public void setId(String id) {
        this.id = id;
    }

    public String getTimestamp() {
        return timestamp;
    }

    public void setTimestamp(String timestamp) {
        this.timestamp = timestamp;
    }
}