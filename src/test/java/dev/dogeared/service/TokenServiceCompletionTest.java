package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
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
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new TokenService(configProperties, redisTemplate);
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
        
        tokenService.storeCompletionToken(jwt, completionId);
        
        verify(valueOperations).set(jwt, completionId, 31536000000L, TimeUnit.MILLISECONDS);
    }

    @Test
    void shouldRetrieveCompletionId() {
        String jwt = "test.jwt.token";
        String expectedId = "test-completion-id";
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(jwt)).thenReturn(expectedId);
        
        String actualId = tokenService.getCompletionId(jwt);
        
        assertEquals(expectedId, actualId);
        verify(valueOperations).get(jwt);
    }

    @Test
    void shouldReturnNullWhenCompletionIdNotFound() {
        String jwt = "nonexistent.jwt.token";
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(jwt)).thenReturn(null);
        
        String actualId = tokenService.getCompletionId(jwt);
        
        assertNull(actualId);
    }

    @Test
    void shouldValidateCompletionTokenInRedis() {
        String jwt = "valid.jwt.token";
        
        when(redisTemplate.hasKey(jwt)).thenReturn(true);
        
        boolean isValid = tokenService.isValidCompletionToken(jwt);
        
        assertTrue(isValid);
        verify(redisTemplate).hasKey(jwt);
    }

    @Test
    void shouldReturnFalseForInvalidCompletionTokenInRedis() {
        String jwt = "invalid.jwt.token";
        
        when(redisTemplate.hasKey(jwt)).thenReturn(false);
        
        boolean isValid = tokenService.isValidCompletionToken(jwt);
        
        assertFalse(isValid);
    }
}