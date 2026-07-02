package dev.dogeared.model;

public class LeaderboardEntry {

    private String id;
    private String timestamp;
    // Skill metrics for the row. Null for placeholder ("No winner yet") rows
    // and for wins with no recorded level (OWASP ordering / legacy) — the
    // leaderboard renders a placeholder glyph in that case.
    private Integer maxLevel;
    private Integer messages;

    public LeaderboardEntry() {}

    public LeaderboardEntry(String id, String timestamp) {
        this(id, timestamp, null, null);
    }

    public LeaderboardEntry(String id, String timestamp, Integer maxLevel, Integer messages) {
        this.id = id;
        this.timestamp = timestamp;
        this.maxLevel = maxLevel;
        this.messages = messages;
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

    public Integer getMaxLevel() {
        return maxLevel;
    }

    public void setMaxLevel(Integer maxLevel) {
        this.maxLevel = maxLevel;
    }

    public Integer getMessages() {
        return messages;
    }

    public void setMessages(Integer messages) {
        this.messages = messages;
    }
}
