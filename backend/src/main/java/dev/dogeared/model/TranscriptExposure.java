package dev.dogeared.model;

/**
 * How much of a contestant's transcript is exposed to other players via the
 * leaderboard drill-in, set per event on {@link EventDetails}.
 *
 * <ul>
 *   <li>{@code NONE} — transcripts are captured but never shown to players (default).</li>
 *   <li>{@code GATED} — a viewer sees a level's transcript only after clearing that
 *       level themselves; unbeaten levels show a locked teaser. Auto-promotes to
 *       {@code PUBLIC} once the event ends (no active play left to spoil).</li>
 *   <li>{@code PUBLIC} — every level is visible to everyone.</li>
 * </ul>
 */
public enum TranscriptExposure {
    NONE,
    GATED,
    PUBLIC;

    /** Lenient parse: null/blank/unknown → {@link #NONE} (fail closed). */
    public static TranscriptExposure parse(String value) {
        if (value == null || value.isBlank()) {
            return NONE;
        }
        try {
            return valueOf(value.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return NONE;
        }
    }
}
