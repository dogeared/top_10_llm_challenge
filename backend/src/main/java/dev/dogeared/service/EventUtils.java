package dev.dogeared.service;

import dev.dogeared.model.EventDetails;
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
        return getCompletionKey(prefix, getEventName(request), scmName, scmUsername);
    }

    public static String getCompletionKey(
            String prefix, String eventName, String scmName, String scmUsername
    ) {
        return prefix + ":" + eventName.toLowerCase() + ":" + scmName.toLowerCase() + ":" + scmUsername.toLowerCase();
    }

    /**
     * Non-throwing classifier for an event's current state. Mirrors the rules
     * EventService.getValidatedEventDetails uses to decide whether to throw —
     * but returns the status instead, so UI surfaces (e.g. the chatbot's
     * /api/chatbot/event-info endpoint) can tell the client what to render
     * without falling through to an exception.
     *
     * Order of checks matters: a malformed event (missing dates) returns
     * INVALID; otherwise UPCOMING/ENDED/EXHAUSTED are evaluated against the
     * configured dates and prize counts in that order; ACTIVE is the default
     * when nothing else applies.
     */
    public static EventStatus computeStatus(EventDetails event) {
        if (event == null) {
            return EventStatus.INVALID;
        }
        if (event.getStartDate() == null || event.getEndDate() == null) {
            return EventStatus.INVALID;
        }
        Instant now = Instant.now();
        if (event.getStartDate().isAfter(now)) {
            return EventStatus.UPCOMING;
        }
        if (event.getEndDate().isBefore(now)) {
            return EventStatus.ENDED;
        }
        if (!event.isPrizeless()
            && event.getClaimedPrizes() != null
            && event.getMaxPrizes() != null
            && event.getClaimedPrizes() >= event.getMaxPrizes()) {
            return EventStatus.EXHAUSTED;
        }
        return EventStatus.ACTIVE;
    }
}