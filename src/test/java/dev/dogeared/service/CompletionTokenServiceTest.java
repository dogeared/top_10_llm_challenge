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

@ExtendWith(MockitoExtension.class)
class CompletionTokenServiceTest {

    @Mock
    private RedisTemplate<String, String> redisTemplate;

    @Mock
    private ValueOperations<String, String> valueOperations;

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Tokens tokens;

    @Mock
    private ConfigProperties.Tokens.CompletionToken completion;

    private CompletionTokenService completionTokenService;

    @BeforeEach
    void setUp() {
        completionTokenService = new CompletionTokenService(redisTemplate, configProperties);
    }

    @Test
    void shouldGenerateUniqueCompletionId() {
        String id1 = completionTokenService.generateUniqueCompletionId();
        String id2 = completionTokenService.generateUniqueCompletionId();
        
        assertNotNull(id1);
        assertNotNull(id2);
        assertNotEquals(id1, id2);
        assertTrue(id1.matches("[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"));
    }

    @Test
    void shouldStoreCompletionToken() {
        String jwt = "test.jwt.token";
        String completionId = "test-completion-id";
        
        when(configProperties.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        
        completionTokenService.storeCompletionToken(jwt, completionId);
        
        verify(valueOperations).set(jwt, completionId, 31536000000L, TimeUnit.MILLISECONDS);
    }

    @Test
    void shouldRetrieveCompletionId() {
        String jwt = "test.jwt.token";
        String expectedId = "test-completion-id";
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(jwt)).thenReturn(expectedId);
        
        String actualId = completionTokenService.getCompletionId(jwt);
        
        assertEquals(expectedId, actualId);
        verify(valueOperations).get(jwt);
    }

    @Test
    void shouldReturnNullWhenCompletionIdNotFound() {
        String jwt = "nonexistent.jwt.token";
        
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);
        when(valueOperations.get(jwt)).thenReturn(null);
        
        String actualId = completionTokenService.getCompletionId(jwt);
        
        assertNull(actualId);
    }

    @Test
    void shouldValidateCompletionToken() {
        String jwt = "valid.jwt.token";
        
        when(redisTemplate.hasKey(jwt)).thenReturn(true);
        
        boolean isValid = completionTokenService.isValidCompletionToken(jwt);
        
        assertTrue(isValid);
        verify(redisTemplate).hasKey(jwt);
    }

    @Test
    void shouldReturnFalseForInvalidCompletionToken() {
        String jwt = "invalid.jwt.token";
        
        when(redisTemplate.hasKey(jwt)).thenReturn(false);
        
        boolean isValid = completionTokenService.isValidCompletionToken(jwt);
        
        assertFalse(isValid);
    }
}