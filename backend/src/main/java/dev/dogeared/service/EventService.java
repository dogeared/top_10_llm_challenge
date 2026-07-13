package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.KeyStorePrefix;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.List;

@Service
public class EventService {

    private final RedisJsonService redisJsonService;
    private final ConfigProperties configProperties;

    private final Logger log = LoggerFactory.getLogger(EventService.class);

    public EventService(
        RedisJsonService redisJsonService,
        ConfigProperties configProperties
    ) {
        this.redisJsonService = redisJsonService;
        this.configProperties = configProperties;
    }
    
    /**
     * Gets event details from Redis based on the event name extracted from the HTTP request.
     * Uses EventUtils to extract the event name (subdomain) and looks it up in Redis
     * using the key format: event:<eventName>. Automatically deserializes JSON to EventDetails.
     *
     * @param eventName the event name
     * @return the event details from Redis parsed as EventDetails
     * @throws InvalidEventException if event name is null, event not found, or parsing fails
     */
    public EventDetails getEventDetails(String eventName) {
        if (eventName == null) {
            log.debug("No event name found in request");
            throw new InvalidEventException("No event name found in request");
        }

        String key = KeyStorePrefix.EVENT + ":" + eventName;

        try {
            EventDetails eventDetails = redisJsonService.get(key, EventDetails.class);

            if (eventDetails == null) {
                log.debug("no event details found for event: {}", eventName);
                throw new InvalidEventException("no event details found for event: " + eventName);
            }

            return eventDetails;
        } catch (InvalidEventException e) {
            throw e; // Re-throw InvalidEventException as-is
        } catch (RuntimeException e) {
            log.error("Error retrieving event details from Redis for event: {}", eventName, e);
            throw new InvalidEventException("Error parsing event details JSON from Redis for event: " + eventName);
        }
    }
    
    /**
     * Gets validated event details from Redis and performs date and prize limit validation.
     * 
     * @param request the HTTP request to extract event name from
     * @return the validated event details from Redis
     * @throws InvalidEventException with UPCOMING status if event hasn't started yet
     * @throws InvalidEventException with ENDED status if event has ended
     * @throws InvalidEventException with EXHAUSTED status if all prizes have been claimed
     */
    public EventDetails getValidatedEventDetails(HttpServletRequest request) {
        // First get the basic event details (this may also throw InvalidEventException)
        String eventName = EventUtils.getEventName(request);
        return getValidatedEventDetails(eventName);
    }

    public EventDetails getValidatedEventDetails(String eventName) {
        EventDetails eventDetails = getEventDetails(eventName);

        Instant now = Instant.now();

        if (eventDetails.getStartDate() == null || eventDetails.getEndDate() == null) {
            throw new InvalidEventException(
                    "Event start or end date is not set", EventUtils.EventStatus.INVALID, eventDetails
            );
        }

        // Check if event hasn't started yet
        if (eventDetails.getStartDate() != null && eventDetails.getStartDate().isAfter(now)) {
            throw new InvalidEventException(
                    "Event has not started yet",
                    EventUtils.EventStatus.UPCOMING,
                    eventDetails
            );
        }

        // Check if event has ended
        if (eventDetails.getEndDate() != null && eventDetails.getEndDate().isBefore(now)) {
            throw new InvalidEventException(
                    "Event has ended",
                    EventUtils.EventStatus.ENDED,
                    eventDetails
            );
        }

        // Check if all prizes have been claimed
        if (eventDetails.getClaimedPrizes() != null && eventDetails.getMaxPrizes() != null
                && eventDetails.getClaimedPrizes() >= eventDetails.getMaxPrizes()) {
            throw new InvalidEventException(
                    "All prizes have been claimed",
                    EventUtils.EventStatus.EXHAUSTED,
                    eventDetails
            );
        }

        return eventDetails;

    }

    /**
     * Lists all event names by scanning the {@code event:*} Redis keyspace and
     * stripping the prefix. Backs the admin console's event grid.
     */
    public List<String> listEventNames() {
        String prefix = KeyStorePrefix.EVENT + ":";
        return redisJsonService.keys(prefix + "*").stream()
            .map(key -> key.substring(prefix.length()))
            .sorted()
            .toList();
    }

    /** True if an event with this name already exists (drives create-vs-update). */
    public boolean eventExists(String eventName) {
        if (eventName == null || eventName.isBlank()) {
            return false;
        }
        return redisJsonService.hasKey(KeyStorePrefix.EVENT + ":" + eventName);
    }

    /** Creates or replaces the event's details in Redis (admin CRUD). */
    public void saveEventDetails(String eventName, EventDetails eventDetails) {
        if (eventName == null || eventName.isBlank()) {
            throw new InvalidEventException("Event name is required");
        }
        redisJsonService.set(KeyStorePrefix.EVENT + ":" + eventName, eventDetails);
    }

    /** Deletes an event's details from Redis (admin CRUD). */
    public void deleteEvent(String eventName) {
        if (eventName == null || eventName.isBlank()) {
            throw new InvalidEventException("Event name is required");
        }
        redisJsonService.delete(KeyStorePrefix.EVENT + ":" + eventName);
    }

    public synchronized EventDetails claimPrize(String eventName) {
        // Get event details again in case anything has changed -
        // may throw InvalidEventException handled by @ExceptionHandler
        EventDetails eventDetails = getValidatedEventDetails(eventName);

        if (eventDetails.getClaimedPrizes() == null) {
            eventDetails.setClaimedPrizes(0);
        }
        eventDetails.setClaimedPrizes(eventDetails.getClaimedPrizes() + 1);

        // Update Redis with new claimed prizes count using automatic JSON serialization
        try {
            String key = KeyStorePrefix.EVENT + ":" + eventName;
            redisJsonService.set(key, eventDetails);
            return eventDetails;
        } catch (Exception e) {
            log.error("Error updating claimed prizes in Redis", e);
            throw new InvalidEventException(
                "Error updating claimed prizes in Redis", EventUtils.EventStatus.FAILED_UPDATE, eventDetails
            );
        }
    }
}