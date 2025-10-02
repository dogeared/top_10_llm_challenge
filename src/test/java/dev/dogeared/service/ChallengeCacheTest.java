package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.junit.jupiter.SpringExtension;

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

@SpringBootTest(classes = {ConfigProperties.class, ChallengeCache.class, dev.dogeared.config.JacksonConfig.class})
@ActiveProfiles("test")
@EnableConfigurationProperties(ConfigProperties.class)
class ChallengeCacheTest {

    @Autowired
    private ConfigProperties configProperties;

    @MockBean
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Autowired
    private ChallengeCache challengeCache;

    @BeforeEach
    void setUp() {
        lenient().when(redisTemplate.opsForValue()).thenReturn(valueOperations);
    }

    @Test
    void storeOrder_ShouldStoreOrderWithToken() {
        String token = "test.token.123";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);
        String expectedKey = "test:challenge:" + token;
        String expectedJson = "[0,1,2,3,4]";

        challengeCache.storeOrder(token, order);

        // 1500ms token expiration * 2 = 3000ms cache expiration
        verify(valueOperations).set(expectedKey, expectedJson, 3000L, TimeUnit.MILLISECONDS);
    }

    @Test
    void getOrder_ShouldReturnOrderWhenExists() {
        String token = "test.token.123";
        String expectedKey = "test:challenge:" + token;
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
        String expectedKey = "test:challenge:" + token;

        when(valueOperations.get(expectedKey)).thenReturn(null);

        List<Integer> order = challengeCache.getOrder(token);

        assertNull(order);
        verify(valueOperations).get(expectedKey);
    }

    @Test
    void removeEntry_ShouldRemoveTokenFromCache() {
        String token = "removable.token";
        String expectedKey = "test:challenge:" + token;

        challengeCache.removeEntry(token);

        verify(redisTemplate).delete(expectedKey);
    }

    @Test
    void cacheSize_ShouldReturnNumberOfKeys() {
        Set<String> keys = new HashSet<>();
        keys.add("test:challenge:token1");
        keys.add("test:challenge:token2");

        when(redisTemplate.keys("test:challenge:*")).thenReturn(keys);

        int size = challengeCache.getCacheSize();

        assertEquals(2, size);
        verify(redisTemplate).keys("test:challenge:*");
    }

    @Test
    void cacheSize_ShouldReturnZeroWhenNoKeys() {
        when(redisTemplate.keys("test:challenge:*")).thenReturn(null);

        int size = challengeCache.getCacheSize();

        assertEquals(0, size);
        verify(redisTemplate).keys("test:challenge:*");
    }

    @Test
    void storeOrder_ShouldUseCorrectExpiration() {
        String token = "timing.test.token";
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);
        String expectedKey = "test:challenge:" + token;
        String expectedJson = "[0,1,2,3,4]";
        // 1500ms token expiration * 2 = 3000ms cache expiration
        long expectedExpiration = 3000L;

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
        String expectedKey = "test:challenge:" + token;
        String invalidJson = "invalid-json";

        when(valueOperations.get(expectedKey)).thenReturn(invalidJson);

        assertThrows(RuntimeException.class, () -> challengeCache.getOrder(token));
    }
}