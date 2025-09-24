package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.exception.InvalidEventException;
import dev.dogeared.model.EventDetails;
import jakarta.servlet.http.HttpServletRequest;
import org.apache.juli.logging.Log;
import org.apache.juli.logging.LogFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Instant;

@Service
public class EventService {
    
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;
    private static final String EVENT_KEY_PREFIX = "event:";

    private static final Log log = LogFactory.getLog(EventService.class);
    
    public EventService(RedisTemplate<String, String> redisTemplate) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
        this.objectMapper.findAndRegisterModules(); // Register JavaTimeModule for Instant support
    }
    
    /**
     * Gets event details from Redis based on the event name extracted from the HTTP request.
     * Uses EventUtils to extract the event name (subdomain) and looks it up in Redis
     * using the key format: event:<eventName>. Parses the JSON string into EventDetails.
     * 
     * @param request the HTTP request to extract event name from
     * @return the event details from Redis parsed as EventDetails, or null if not found or parsing fails
     */
    public EventDetails getEventDetails(HttpServletRequest request) {
        String eventName = EventUtils.getEventName(request);
        
        if (eventName == null) {
            log.debug("No event name found in request");
            throw new InvalidEventException("No event name found in request");
        }
        
        String key = EVENT_KEY_PREFIX + eventName;
        String jsonValue = redisTemplate.opsForValue().get(key);
        
        if (jsonValue == null) {
            log.debug("no event details found for event: " + eventName);
            throw new InvalidEventException("no event details found for event: " + eventName);
        }
        
        try {
            return objectMapper.readValue(jsonValue, EventDetails.class);
        } catch (Exception e) {
            log.error(
            "Error parsing event details JSON from Redis for event: " + eventName + "with json: " + jsonValue, e);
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
        EventDetails eventDetails = getEventDetails(request);
        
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
}