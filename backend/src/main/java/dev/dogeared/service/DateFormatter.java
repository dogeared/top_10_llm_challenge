package dev.dogeared.service;

import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.Locale;

public class DateFormatter {

    private static final DateTimeFormatter HUMAN_READABLE_FORMATTER =
        DateTimeFormatter.ofPattern("MMMM d, yyyy 'at' h:mm a z", Locale.ENGLISH);

    /**
     * Parses an ISO-8601 timestamp string to an Instant.
     * Returns Instant.MIN if the timestamp is null or invalid.
     *
     * @param timestamp the ISO-8601 timestamp string
     * @return the parsed Instant, or Instant.MIN on error
     */
    public static Instant parseTimestamp(String timestamp) {
        if (timestamp == null) {
            return Instant.MIN;
        }
        try {
            return Instant.parse(timestamp);
        } catch (Exception e) {
            return Instant.MIN;
        }
    }

    /**
     * Formats an Instant to a human-readable string using the specified timezone.
     * Example: "October 7, 2025 at 3:45 PM EDT"
     *
     * @param instant the Instant to format
     * @param timezone the timezone string (e.g., "America/New_York")
     * @return formatted date string, or null if instant is null
     */
    public static String formatInstant(Instant instant, String timezone) {
        if (instant == null) {
            return null;
        }

        ZoneId zoneId = timezone != null ? ZoneId.of(timezone) : ZoneId.systemDefault();
        return instant.atZone(zoneId).format(HUMAN_READABLE_FORMATTER);
    }

    public static String formatInstant(String datetime, String timezone) {
        return formatInstant(parseTimestamp(datetime), timezone);
    }
}
