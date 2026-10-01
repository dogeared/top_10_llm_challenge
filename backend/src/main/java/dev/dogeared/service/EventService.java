package dev.dogeared.service;

import dev.dogeared.event.EventStore;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.EventDetails;
import dev.dogeared.model.KeyStorePrefix;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.TreeSet;

/**
 * Event definitions are stored in Postgres ({@link EventStore}). This class keeps its original
 * public API so every caller (controllers, the admin console, event-util) is unchanged.
 *
 * <p><b>Transition to Postgres:</b> while {@code events.redis-fallback.enabled} is true (default),
 * reads that miss Postgres fall back to the legacy Redis {@code event:<name>} keys and lazily copy
 * what they find into Postgres; writes go to Postgres <em>and</em> Redis (dual-write) so a deploy
 * rollback leaves Redis current — including claim counts. A later release flips the flag off and
 * removes the Redis paths. See the README "Migrating events to Postgres" runbook.
 */
@Service
public class EventService {

    private final EventStore eventStore;
    private final RedisJsonService redisJsonService;
    private final boolean redisFallbackEnabled;

    private final Logger log = LoggerFactory.getLogger(EventService.class);

    public EventService(EventStore eventStore,
                        RedisJsonService redisJsonService,
                        @Value("${events.redis-fallback.enabled:true}") boolean redisFallbackEnabled) {
        this.eventStore = eventStore;
        this.redisJsonService = redisJsonService;
        this.redisFallbackEnabled = redisFallbackEnabled;
    }

    /**
     * Gets an event by name from Postgres, falling back to the legacy Redis key during the
     * transition (and backfilling Postgres on the way through).
     *
     * @throws InvalidEventException if the name is null, the event is not found, or Redis JSON
     *                               parsing fails
     */
    public EventDetails getEventDetails(String eventName) {
        if (eventName == null) {
            log.debug("No event name found in request");
            throw new InvalidEventException("No event name found in request");
        }

        Optional<EventDetails> fromPostgres = eventStore.find(eventName);
        if (fromPostgres.isPresent()) {
            return fromPostgres.get();
        }

        if (redisFallbackEnabled) {
            EventDetails fromRedis = readFromRedis(eventName);
            if (fromRedis != null) {
                backfill(eventName, fromRedis);
                return fromRedis;
            }
        }

        log.debug("no event details found for event: {}", eventName);
        throw new InvalidEventException("no event details found for event: " + eventName);
    }

    /**
     * Gets validated event details and performs date and prize limit validation.
     *
     * @throws InvalidEventException UPCOMING if not started, ENDED if over, EXHAUSTED if all prizes
     *                               claimed, INVALID if dates are unset
     */
    public EventDetails getValidatedEventDetails(HttpServletRequest request) {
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
        if (eventDetails.getStartDate().isAfter(now)) {
            throw new InvalidEventException(
                "Event has not started yet", EventUtils.EventStatus.UPCOMING, eventDetails
            );
        }
        if (eventDetails.getEndDate().isBefore(now)) {
            throw new InvalidEventException(
                "Event has ended", EventUtils.EventStatus.ENDED, eventDetails
            );
        }
        if (!eventDetails.isPrizeless()
                && eventDetails.getClaimedPrizes() != null && eventDetails.getMaxPrizes() != null
                && eventDetails.getClaimedPrizes() >= eventDetails.getMaxPrizes()) {
            throw new InvalidEventException(
                "All prizes have been claimed", EventUtils.EventStatus.EXHAUSTED, eventDetails
            );
        }

        return eventDetails;
    }

    /** All event names — Postgres plus (during the transition) any Redis-only events, deduped. */
    public List<String> listEventNames() {
        TreeSet<String> names = new TreeSet<>(eventStore.names());
        if (redisFallbackEnabled) {
            String prefix = KeyStorePrefix.EVENT + ":";
            redisJsonService.keys(prefix + "*").forEach(key -> names.add(key.substring(prefix.length())));
        }
        return new ArrayList<>(names);
    }

    /** True if an event with this name exists in Postgres or (during the transition) Redis. */
    public boolean eventExists(String eventName) {
        if (eventName == null || eventName.isBlank()) {
            return false;
        }
        if (eventStore.exists(eventName)) {
            return true;
        }
        return redisFallbackEnabled && redisJsonService.hasKey(redisKey(eventName));
    }

    /** Creates or replaces the event in Postgres, dual-writing to Redis during the transition. */
    public void saveEventDetails(String eventName, EventDetails eventDetails) {
        if (eventName == null || eventName.isBlank()) {
            throw new InvalidEventException("Event name is required");
        }
        eventStore.save(eventName, eventDetails);
        mirrorToRedis(eventName, eventDetails);
    }

    /** Deletes the event from Postgres, and from Redis during the transition. */
    public void deleteEvent(String eventName) {
        if (eventName == null || eventName.isBlank()) {
            throw new InvalidEventException("Event name is required");
        }
        eventStore.delete(eventName);
        if (redisFallbackEnabled) {
            try {
                redisJsonService.delete(redisKey(eventName));
            } catch (RuntimeException e) {
                log.warn("Redis delete failed for event {} (Postgres is source of truth)", eventName, e);
            }
        }
    }

    /**
     * Claims one prize atomically. Validation (dates/exhausted) runs first — this also backfills the
     * event into Postgres via the read-through — then a single conditional UPDATE increments the
     * count, which also settles any concurrent race (no more {@code synchronized}).
     */
    public EventDetails claimPrize(String eventName) {
        EventDetails validated = getValidatedEventDetails(eventName);

        if (!eventStore.incrementClaimed(eventName)) {
            // Passed validation but the atomic increment found it exhausted — a concurrent claim won.
            throw new InvalidEventException(
                "All prizes have been claimed", EventUtils.EventStatus.EXHAUSTED, validated
            );
        }

        EventDetails updated = eventStore.find(eventName).orElse(validated);
        mirrorToRedis(eventName, updated);
        return updated;
    }

    // --- Redis transition helpers ---

    private EventDetails readFromRedis(String eventName) {
        try {
            EventDetails details = redisJsonService.get(redisKey(eventName), EventDetails.class);
            // A pre-4.5.0 event stored one claim window for the whole event. Push it down onto the
            // currencies before anyone reads a window off them, or the backfill to Postgres would
            // persist currencies with no window at all and every claim would be rejected.
            PrizeClaimWindows.applyLegacyEventWindow(details);
            return details;
        } catch (RuntimeException e) {
            log.error("Error retrieving/parsing event details from Redis for event: {}", eventName, e);
            throw new InvalidEventException(
                "Error parsing event details JSON from Redis for event: " + eventName);
        }
    }

    /** Copy a Redis-only event into Postgres on first read. Best-effort: a read must still succeed. */
    private void backfill(String eventName, EventDetails eventDetails) {
        try {
            eventStore.save(eventName, eventDetails);
        } catch (RuntimeException e) {
            log.warn("Read-through backfill to Postgres failed for event {}", eventName, e);
        }
    }

    private void mirrorToRedis(String eventName, EventDetails eventDetails) {
        if (!redisFallbackEnabled) {
            return;
        }
        try {
            redisJsonService.set(redisKey(eventName), eventDetails);
        } catch (RuntimeException e) {
            log.warn("Dual-write to Redis failed for event {} (Postgres is source of truth)", eventName, e);
        }
    }

    private static String redisKey(String eventName) {
        return KeyStorePrefix.EVENT + ":" + eventName;
    }
}
