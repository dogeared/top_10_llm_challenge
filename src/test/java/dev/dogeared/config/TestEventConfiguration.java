package dev.dogeared.config;

import dev.dogeared.model.EventDetails;
import dev.dogeared.service.RedisJsonService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;

import java.time.Instant;

import jakarta.annotation.PostConstruct;

@TestConfiguration
public class TestEventConfiguration {

    @Autowired
    private RedisJsonService redisJsonService;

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

            // Set prize claim dates
            testEvent.setPrizeClaimStartDate(Instant.parse("2024-01-01T00:00:00Z"));
            testEvent.setPrizeClaimEndDate(Instant.parse("2030-12-31T23:59:59Z"));

            // Store in Redis with keys for both localhost and test:event hostnames
            String eventPrefix = configProperties.getApplication().getKeyStorePrefixes().getEvent();
            redisJsonService.set(eventPrefix + ":localhost", testEvent);
            redisJsonService.set(eventPrefix + ":test-event", testEvent);
        } catch (Exception e) {
            throw new RuntimeException("Failed to setup test event data", e);
        }
    }
}