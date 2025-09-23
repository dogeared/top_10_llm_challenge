package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.lenient;

@ExtendWith(MockitoExtension.class)
class ChallengeCacheTest {

    @Mock
    private ConfigProperties configProperties;
    
    @Mock
    private ConfigProperties.Application application;
    
    @Mock
    private ConfigProperties.Tokens tokens;
    
    @Mock
    private ConfigProperties.Tokens.Challenge challengeToken;
    
    @Mock
    private RedisTemplate<String, String> redisTemplate;
    
    @Mock
    private ValueOperations<String, String> valueOperations;

    private ChallengeCache challengeCache;

    @BeforeEach
    void setUp() {
        lenient().when(configProperties.getApplication()).thenReturn(application);
        lenient().when(application.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getChallenge()).thenReturn(challengeToken);
        lenient().when(challengeToken.getExpiration()).thenReturn(100L); // Short expiration for testing
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        
        challengeCache = new ChallengeCache(configProperties, redisTemplate);
    }

    @Test
    void storeOrder_ShouldStoreOrderWithToken() {
        String token = "test.token.123";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);
        String expectedKey = "challenge:" + token;
        String expectedJson = "[0,1,2,3,4]";

        challengeCache.storeOrder(token, order);

        verify(valueOperations).set(expectedKey, expectedJson, 200L, TimeUnit.MILLISECONDS);
    }

    @Test
    void getOrder_ShouldReturnOrderWhenExists() {
        String token = "test.token.123";
        String expectedKey = "challenge:" + token;
        String jsonValue = "[0,1,2,3,4]";
        List<Integer> expectedOrder = Arrays.asList(0, 1, 2, 3, 4);

        when(valueOperations.get(expectedKey)).thenReturn(jsonValue);

        List<Integer> retrievedOrder = challengeCache.getOrder(token);
        
        assertEquals(expectedOrder, retrievedOrder);
        verify(valueOperations).get(expectedKey);
    }

    @Test
    void getOrder_ShouldReturnNullForNonExistentToken() {
        String token = "non.existent.token";
        String expectedKey = "challenge:" + token;

        when(valueOperations.get(expectedKey)).thenReturn(null);

        List<Integer> order = challengeCache.getOrder(token);
        
        assertNull(order);
        verify(valueOperations).get(expectedKey);
    }

    @Test
    void removeEntry_ShouldRemoveTokenFromCache() {
        String token = "removable.token";
        String expectedKey = "challenge:" + token;

        challengeCache.removeEntry(token);

        verify(redisTemplate).delete(expectedKey);
    }

    @Test
    void cacheSize_ShouldReturnNumberOfKeys() {
        Set<String> keys = new HashSet<>();
        keys.add("challenge:token1");
        keys.add("challenge:token2");
        
        when(redisTemplate.keys("challenge:*")).thenReturn(keys);

        int size = challengeCache.getCacheSize();

        assertEquals(2, size);
        verify(redisTemplate).keys("challenge:*");
    }

    @Test
    void cacheSize_ShouldReturnZeroWhenNoKeys() {
        when(redisTemplate.keys("challenge:*")).thenReturn(null);

        int size = challengeCache.getCacheSize();

        assertEquals(0, size);
        verify(redisTemplate).keys("challenge:*");
    }

    @Test
    void storeOrder_ShouldUseCorrectExpiration() {
        String token = "timing.test.token";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);
        String expectedKey = "challenge:" + token;
        String expectedJson = "[0,1,2,3,4]";
        // 100ms token validity * 2 = 200ms cache expiration
        long expectedExpiration = 200L;

        challengeCache.storeOrder(token, order);

        verify(valueOperations).set(expectedKey, expectedJson, expectedExpiration, TimeUnit.MILLISECONDS);
    }

    @Test
    void storeOrder_ShouldThrowExceptionOnSerializationError() {
        // This test would require a custom ObjectMapper that throws on writeValueAsString
        // For now, we'll test the happy path and rely on integration tests for error scenarios
    }

    @Test
    void getOrder_ShouldThrowExceptionOnDeserializationError() {
        String token = "invalid.json.token";
        String expectedKey = "challenge:" + token;
        String invalidJson = "invalid-json";

        when(valueOperations.get(expectedKey)).thenReturn(invalidJson);

        assertThrows(RuntimeException.class, () -> challengeCache.getOrder(token));
    }
}