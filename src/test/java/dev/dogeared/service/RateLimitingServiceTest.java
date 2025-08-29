package dev.dogeared.service;

import dev.dogeared.config.RateLimitingProperties;
import io.github.bucket4j.Bucket;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class RateLimitingServiceTest {

    private RateLimitingService rateLimitingService;
    private RateLimitingProperties rateLimitingProperties;

    @BeforeEach
    void setUp() {
        rateLimitingProperties = new RateLimitingProperties();
        rateLimitingProperties.setBurstCapacity(5);
        rateLimitingProperties.setRequestsPerMinute(10);
        rateLimitingService = new RateLimitingService(rateLimitingProperties);
    }

    @Test
    void shouldCreateNewBucket() {
        Bucket bucket = rateLimitingService.createNewBucket();
        assertNotNull(bucket);
        assertTrue(bucket.tryConsume(1));
    }

    @Test
    void shouldResolveSameBucketForSameKey() {
        String key = "test-key";
        Bucket bucket1 = rateLimitingService.resolveBucket(key);
        Bucket bucket2 = rateLimitingService.resolveBucket(key);
        
        assertSame(bucket1, bucket2);
    }

    @Test
    void shouldResolveDifferentBucketsForDifferentKeys() {
        Bucket bucket1 = rateLimitingService.resolveBucket("key1");
        Bucket bucket2 = rateLimitingService.resolveBucket("key2");
        
        assertNotSame(bucket1, bucket2);
    }

    @Test
    void shouldAllowRequestsWithinLimit() {
        String key = "test-limit";
        
        // Should allow first 5 requests (burst limit)
        for (int i = 0; i < 5; i++) {
            assertTrue(rateLimitingService.isAllowed(key), 
                "Request " + (i + 1) + " should be allowed");
        }
    }

    @Test
    void shouldRejectRequestsExceedingLimit() {
        String key = "test-exceeded";
        
        // Consume the burst limit of 5 requests
        for (int i = 0; i < 5; i++) {
            assertTrue(rateLimitingService.isAllowed(key));
        }
        
        // 6th request should be rejected
        assertFalse(rateLimitingService.isAllowed(key), 
            "6th request should be rejected");
    }

    @Test
    void shouldIsolateDifferentKeys() {
        String key1 = "user1";
        String key2 = "user2";
        
        // Exhaust limit for key1
        for (int i = 0; i < 5; i++) {
            assertTrue(rateLimitingService.isAllowed(key1));
        }
        assertFalse(rateLimitingService.isAllowed(key1));
        
        // key2 should still be allowed
        assertTrue(rateLimitingService.isAllowed(key2));
    }

    @Test
    void shouldUseConfiguredBurstCapacity() {
        // Test with different burst capacity
        rateLimitingProperties.setBurstCapacity(3);
        rateLimitingProperties.setRequestsPerMinute(6);
        RateLimitingService customService = new RateLimitingService(rateLimitingProperties);
        
        String key = "test-custom-burst";
        
        // Should allow first 3 requests (custom burst limit)
        for (int i = 0; i < 3; i++) {
            assertTrue(customService.isAllowed(key), 
                "Request " + (i + 1) + " should be allowed");
        }
        
        // 4th request should be rejected
        assertFalse(customService.isAllowed(key), 
            "4th request should be rejected with burst capacity of 3");
    }
}