package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.service.RedisJsonService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceCompletionTest {

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Application application;

    @Mock
    private ConfigProperties.Tokens tokens;

    @Mock
    private ConfigProperties.Tokens.CompletionToken completion;

    @Mock
    private ConfigProperties.Application.KeyStorePrefixes keyStorePrefixes;

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private ObjectMapper objectMapper;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        // Initialize real ObjectMapper for JSON parsing
        objectMapper = new ObjectMapper();
        objectMapper.findAndRegisterModules();

        lenient().when(configProperties.getApplication()).thenReturn(application);
        lenient().when(application.getTokens()).thenReturn(tokens);
        lenient().when(tokens.getSharedSecret()).thenReturn("test-shared-secret-that-is-long-enough-for-hs256-algorithm");
        lenient().when(application.getKeyStorePrefixes()).thenReturn(keyStorePrefixes);
        lenient().when(keyStorePrefixes.getComplete()).thenReturn("test:complete");
        lenient().when(keyStorePrefixes.getOrderSuccess()).thenReturn("test:order-success");
        // Create RedisJsonService mock
        RedisJsonService redisJsonService = mock(RedisJsonService.class);
        tokenService = new TokenService(configProperties, redisTemplate, redisJsonService);
    }

    @Test
    void shouldGenerateCompletionToken() {
        String completionId = "test-completion-id-123";
        
        when(configProperties.getApplication()).thenReturn(application);
        when(application.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        
        String completionToken = tokenService.generateCompletionToken(completionId);
        
        assertNotNull(completionToken);
        assertTrue(completionToken.length() > 50); // JWT should be reasonably long
        assertTrue(completionToken.contains(".")); // JWT should have parts separated by dots
    }

    @Test
    void shouldExtractCompletionIdFromToken() {
        String completionId = "test-completion-id-456";
        
        when(configProperties.getApplication()).thenReturn(application);
        when(application.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        
        String completionToken = tokenService.generateCompletionToken(completionId);
        String extractedId = tokenService.getCompletionIdFromToken(completionToken);
        
        assertEquals(completionId, extractedId);
    }

    @Test
    void shouldReturnNullForInvalidCompletionToken() {
        String invalidToken = "invalid.token.here";
        
        String extractedId = tokenService.getCompletionIdFromToken(invalidToken);
        
        assertNull(extractedId);
    }

    @Test
    void shouldReturnNullForNullCompletionToken() {
        String extractedId = tokenService.getCompletionIdFromToken(null);
        
        assertNull(extractedId);
    }

    @Test
    void shouldValidateCompletionToken() {
        String completionId = "test-completion-id-789";
        
        when(configProperties.getApplication()).thenReturn(application);
        when(application.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        
        String completionToken = tokenService.generateCompletionToken(completionId);
        
        assertTrue(tokenService.isTokenValid(completionToken));
    }

    @Test
    void shouldHandleCompletionTokenWithLongExpiration() throws InterruptedException {
        String completionId = "test-long-expiration";
        
        when(configProperties.getApplication()).thenReturn(application);
        when(application.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        
        String completionToken = tokenService.generateCompletionToken(completionId);
        
        // Wait a short time to ensure the token doesn't expire immediately
        Thread.sleep(100);
        
        assertTrue(tokenService.isTokenValid(completionToken));
        assertEquals(completionId, tokenService.getCompletionIdFromToken(completionToken));
    }

    // Tests for methods moved from CompletionTokenService
    
    @Test
    void shouldGenerateUniqueCompletionId() {
        String id1 = tokenService.generateUniqueCompletionId();
        String id2 = tokenService.generateUniqueCompletionId();
        
        assertNotNull(id1);
        assertNotNull(id2);
        assertNotEquals(id1, id2);
        assertTrue(id1.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    @Test
    void shouldStoreCompletionToken() {
        String jwt = "test.jwt.token";
        String completionId = "test-completion-id";

        when(configProperties.getApplication()).thenReturn(application);
        when(application.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        tokenService.storeCompletionToken(completionId, jwt);

        verify(valueOperations).set(
            "test:order-success:" + completionId,
            jwt, 31536000000L, TimeUnit.MILLISECONDS
        );
    }

    @Test
    void shouldRetrieveCompletionToken() {
        String jwt = "test.jwt.token";
        String completionId = "test-completion-id";
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("test:order-success:" + completionId)).thenReturn(jwt);
        
        String actualToken = tokenService.getCompletionToken(completionId);
        
        assertEquals(jwt, actualToken);
        verify(valueOperations).get("test:order-success:" + completionId);
    }

    @Test
    void shouldReturnNullWhenCompletionIdNotFound() {
        String completionId = "nonexistent-completion-id";
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get("test:order-success:" + completionId)).thenReturn(null);
        
        String actualToken = tokenService.getCompletionToken(completionId);
        
        assertNull(actualToken);
    }

    @Test
    void shouldValidateCompletionIdInRedis() {
        String completionId = "valid-completion-id";
        
        when(redisTemplate.hasKey("test:order-success:" + completionId)).thenReturn(true);
        
        boolean isValid = tokenService.isValidCompletionId(completionId);
        
        assertTrue(isValid);
        verify(redisTemplate).hasKey("test:order-success:" + completionId);
    }

    @Test
    void shouldReturnFalseForInvalidCompletionIdInRedis() {
        String completionId = "invalid-completion-id";
        
        when(redisTemplate.hasKey("test:order-success:" + completionId)).thenReturn(false);
        
        boolean isValid = tokenService.isValidCompletionId(completionId);
        
        assertFalse(isValid);
    }
}