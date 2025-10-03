package dev.dogeared.service;

import jakarta.servlet.http.HttpServletRequest;

import java.time.Instant;

public class EventUtils {

    public enum EventStatus {
        UPCOMING,
        ACTIVE,
        ENDED,
        EXHAUSTED,
        INVALID,
        FAILED_UPDATE
    }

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
     * Extracts the event (subdomain) from the HTTP request.
     * If the host contains dots, returns the first part (subdomain).
     * If there are no dots (like localhost), returns the entire host.
     * 
     * @param request the HTTP request
     * @return the subdomain or host
     */
    public static String getEventName(HttpServletRequest request) {
        String host = request.getServerName();
        
        if (host == null) {
            return null;
        }
        
        // If no dots in the host (like localhost), return the entire host
        if (!host.contains(".")) {
            return host;
        }
        
        // Extract the subdomain (first part before the first dot)
        String[] parts = host.split("\\.");
        return parts[0];
    }

    public static String getCompletionKey(
        HttpServletRequest request, String prefix, String scmName, String scmUsername
    ) {
        return
            prefix + ":" + getEventName(request).toLowerCase() + ":" +
            scmName.toLowerCase() + ":" + scmUsername.toLowerCase();
    }
}