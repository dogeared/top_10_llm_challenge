package dev.dogeared.config;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.model.EventDetails;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.core.RedisTemplate;

import java.time.Instant;

import jakarta.annotation.PostConstruct;

@TestConfiguration
public class TestEventConfiguration {

    @Autowired
    private RedisTemplate<String, String> redisTemplate;

    @Autowired
    private ConfigProperties configProperties;

    @PostConstruct
    public void setupTestEventData() {
        try {
            // Create test event data
            EventDetails testEvent = new EventDetails(
                15,  // prizeValue
                100, // maxPrizes
                0,   // claimedPrizes
                Instant.parse("2024-01-01T00:00:00Z"), // startDate
                Instant.parse("2030-12-31T23:59:59Z"),  // endDate
                "UTC" // timezone
            );

            // Store in Redis with keys for both localhost and test:event hostnames
            ObjectMapper objectMapper = new ObjectMapper();
            objectMapper.findAndRegisterModules(); // For Instant support
            String jsonValue = objectMapper.writeValueAsString(testEvent);

            String eventPrefix = configProperties.getApplication().getKeyStorePrefixes().getEvent();
            redisTemplate.opsForValue().set(eventPrefix + ":localhost", jsonValue);
            redisTemplate.opsForValue().set(eventPrefix + ":test-event", jsonValue);
        } catch (Exception e) {
            throw new RuntimeException("Failed to setup test event data", e);
        }
    }
}