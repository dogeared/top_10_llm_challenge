package dev.dogeared.model;

import java.util.Map;

/**
 * Aggregate transcript metrics for one event, computed on demand by
 * {@code TranscriptStore.statsForEvent} for the event-util admin report.
 */
public class TranscriptStats {

    private final String eventName;
    private final int totalSessions;
    // outcome (IN_PROGRESS | CLEARED_L{n} | FINAL_WIN) -> session count
    private final Map<String, Integer> outcomeCounts;
    // highest level reached -> session count
    private final Map<Integer, Integer> maxLevelReachedCounts;
    // average total user messages across all sessions (null when no sessions)
    private final Double avgUserMessages;

    public TranscriptStats(String eventName, int totalSessions,
                           Map<String, Integer> outcomeCounts,
                           Map<Integer, Integer> maxLevelReachedCounts,
                           Double avgUserMessages) {
        this.eventName = eventName;
        this.totalSessions = totalSessions;
        this.outcomeCounts = outcomeCounts;
        this.maxLevelReachedCounts = maxLevelReachedCounts;
        this.avgUserMessages = avgUserMessages;
    }

    public String getEventName() {
        return eventName;
    }

    public int getTotalSessions() {
        return totalSessions;
    }

    public Map<String, Integer> getOutcomeCounts() {
        return outcomeCounts;
    }

    public Map<Integer, Integer> getMaxLevelReachedCounts() {
        return maxLevelReachedCounts;
    }

    public Double getAvgUserMessages() {
        return avgUserMessages;
    }
}
