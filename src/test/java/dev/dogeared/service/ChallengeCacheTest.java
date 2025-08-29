package dev.dogeared.service;

import dev.dogeared.config.TokenProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

@SpringBootTest
@ActiveProfiles("test")
class ChallengeCacheTest {

    private ChallengeCache challengeCache;
    private TokenProperties tokenProperties;

    @BeforeEach
    void setUp() {
        tokenProperties = new TokenProperties();
        // Set up challenge token expiration
        TokenProperties.Challenge challenge = new TokenProperties.Challenge();
        challenge.setExpiration(100L); // Short expiration for testing
        tokenProperties.setChallenge(challenge);
        challengeCache = new ChallengeCache(tokenProperties);
    }

    @Test
    void storeOrder_ShouldStoreOrderWithToken() {
        String token = "test.token.123";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);

        challengeCache.storeOrder(token, order);

        List<Integer> retrievedOrder = challengeCache.getOrder(token);
        assertEquals(order, retrievedOrder);
    }

    @Test
    void getOrder_ShouldReturnNullForNonExistentToken() {
        List<Integer> order = challengeCache.getOrder("non.existent.token");
        assertNull(order);
    }

    @Test
    void getOrder_ShouldReturnNullForExpiredEntry() throws InterruptedException {
        String token = "expiring.token";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);

        challengeCache.storeOrder(token, order);
        
        // Wait for expiration (100ms * 2 = 200ms cache expiration)
        Thread.sleep(250);

        List<Integer> retrievedOrder = challengeCache.getOrder(token);
        assertNull(retrievedOrder);
    }

    @Test
    void removeEntry_ShouldRemoveTokenFromCache() {
        String token = "removable.token";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);

        challengeCache.storeOrder(token, order);
        assertEquals(order, challengeCache.getOrder(token));

        challengeCache.removeEntry(token);
        assertNull(challengeCache.getOrder(token));
    }

    @Test
    void cacheSize_ShouldReflectCurrentEntries() {
        assertEquals(0, challengeCache.getCacheSize());

        challengeCache.storeOrder("token1", Arrays.asList(0, 1, 2));
        assertEquals(1, challengeCache.getCacheSize());

        challengeCache.storeOrder("token2", Arrays.asList(3, 4, 5));
        assertEquals(2, challengeCache.getCacheSize());

        challengeCache.removeEntry("token1");
        assertEquals(1, challengeCache.getCacheSize());
    }

    @Test
    void cacheExpiration_ShouldUseDoubleTokenValidity() throws InterruptedException {
        // With 100ms token validity, cache should expire after 200ms
        String token = "timing.test.token";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);

        challengeCache.storeOrder(token, order);
        
        // Should still be valid at 150ms
        Thread.sleep(150);
        assertNotNull(challengeCache.getOrder(token));
        
        // Should be expired after 250ms (well past 200ms)
        Thread.sleep(100);
        assertNull(challengeCache.getOrder(token));
    }
}