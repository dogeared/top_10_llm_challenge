package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class TokenServiceCompletionTest {

    @Mock
    private ConfigProperties configProperties;

    @Mock
    private ConfigProperties.Tokens tokens;

    @Mock
    private ConfigProperties.Tokens.CompletionToken completion;

    private TokenService tokenService;

    @BeforeEach
    void setUp() {
        tokenService = new TokenService(configProperties);
    }

    @Test
    void shouldGenerateCompletionToken() {
        String completionId = "test-completion-id-123";
        
        when(configProperties.getTokens()).thenReturn(tokens);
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
        
        when(configProperties.getTokens()).thenReturn(tokens);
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
        
        when(configProperties.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        
        String completionToken = tokenService.generateCompletionToken(completionId);
        
        assertTrue(tokenService.isTokenValid(completionToken));
    }

    @Test
    void shouldHandleCompletionTokenWithLongExpiration() throws InterruptedException {
        String completionId = "test-long-expiration";
        
        when(configProperties.getTokens()).thenReturn(tokens);
        when(tokens.getCompletion()).thenReturn(completion);
        when(completion.getExpiration()).thenReturn(31536000000L);
        
        String completionToken = tokenService.generateCompletionToken(completionId);
        
        // Wait a short time to ensure the token doesn't expire immediately
        Thread.sleep(100);
        
        assertTrue(tokenService.isTokenValid(completionToken));
        assertEquals(completionId, tokenService.getCompletionIdFromToken(completionToken));
    }
}