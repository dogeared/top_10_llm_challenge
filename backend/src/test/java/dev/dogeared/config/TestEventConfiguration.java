package dev.dogeared.config;

import dev.dogeared.model.EventDetails;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.service.RedisJsonService;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;

import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;

import jakarta.annotation.PostConstruct;

@TestConfiguration
public class TestEventConfiguration {

    @Autowired
    private RedisJsonService redisJsonService;

    @PostConstruct
    public void setupTestEventData() {
        try {
            // Create test event data
            EventDetails testEvent = new EventDetails(
                100, // maxPrizes
                0,   // claimedPrizes
                Instant.parse("2024-01-01T00:00:00Z"), // startDate
                Instant.parse("2030-12-31T23:59:59Z"),  // endDate
                "UTC" // timezone
            );

            // The claim window hangs off the currency, so the test event needs one to be claimable.
            EventDetails.CurrencyDetails usd = new EventDetails.CurrencyDetails();
            usd.seteGifterProductId("MGWGCPB");
            usd.setPrizeValue(15);
            usd.setRegions(java.util.List.of("United States of America"));
            usd.setClaimStartDate(Instant.parse("2024-01-01T00:00:00Z"));
            usd.setClaimEndDate(Instant.parse("2030-12-31T23:59:59Z"));
            testEvent.setCurrencies(new LinkedHashMap<>(Map.of("USD", usd)));

            // Store in Redis with keys for both localhost and test:event hostnames
            String eventPrefix = KeyStorePrefix.EVENT.toString();
            redisJsonService.set(eventPrefix + ":localhost", testEvent);
            redisJsonService.set(eventPrefix + ":test-event", testEvent);
        } catch (Exception e) {
            throw new RuntimeException("Failed to setup test event data", e);
        }
    }
}