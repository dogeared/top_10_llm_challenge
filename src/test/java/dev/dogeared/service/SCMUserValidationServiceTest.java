package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.junit.jupiter.MockitoExtension;

import static org.junit.jupiter.api.Assertions.*;

@ExtendWith(MockitoExtension.class)
class SCMUserValidationServiceTest {

    private SCMUserValidationService service;
    private ObjectMapper objectMapper;

    @BeforeEach
    void setUp() {
        objectMapper = new ObjectMapper();
        service = new SCMUserValidationService(objectMapper);
    }

    @Test
    void validateGitHub_WithNullUrl_ShouldThrowException() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, 
            () -> service.validateGitHub(null, 30));
        
        assertEquals("URL cannot be null or empty", exception.getMessage());
    }

    @Test
    void validateGitHub_WithEmptyUrl_ShouldThrowException() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, 
            () -> service.validateGitHub("", 30));
        
        assertEquals("URL cannot be null or empty", exception.getMessage());
    }

    @Test
    void validateGitHub_WithWhitespaceUrl_ShouldThrowException() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, 
            () -> service.validateGitHub("   ", 30));
        
        assertEquals("URL cannot be null or empty", exception.getMessage());
    }

    @Test
    void validateGitHub_WithNegativeMinimumDays_ShouldThrowException() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class, 
            () -> service.validateGitHub("https://github.com/octocat", -1));
        
        assertEquals("Minimum days must be non-negative", exception.getMessage());
    }

    @Test
    void validateGitHub_WithInvalidUrl_ShouldReturnFalse() {
        boolean result = service.validateGitHub("https://invalid-url.com/user", 30);
        
        assertFalse(result);
    }

    @Test
    void validateGitHub_WithNonExistentUser_ShouldReturnFalse() {
        // Using a very unlikely username that should not exist
        boolean result = service.validateGitHub("https://github.com/nonexistent-user-12345-abcdef", 30);
        
        assertFalse(result);
    }

    @Test
    void validateGitHub_WithValidGitHubUrl_ShouldExtractUsername() {
        // Test with octocat (GitHub's mascot account, created in 2011)
        // This should pass for reasonable minimum days requirements
        boolean result = service.validateGitHub("https://github.com/octocat", 1000); // ~3 years
        
        assertTrue(result, "octocat account should be old enough");
    }

    @Test
    void validateGitHub_WithGitHubRawUrl_ShouldExtractUsername() {
        // Test with raw.githubusercontent.com URL format
        boolean result = service.validateGitHub("https://raw.githubusercontent.com/octocat/Hello-World/master/README", 1000);
        
        assertTrue(result, "Should extract username from raw.githubusercontent.com URL");
    }

    @Test
    void validateGitHub_WithRecentAccount_ShouldFailForHighMinimumDays() {
        // Test with a very high minimum days requirement that even old accounts won't meet
        boolean result = service.validateGitHub("https://github.com/octocat", 10000); // ~27 years
        
        assertFalse(result, "Should fail for unrealistic minimum days requirement");
    }

    @Test
    void validateGitHub_WithZeroMinimumDays_ShouldAlwaysPassForValidUser() {
        boolean result = service.validateGitHub("https://github.com/octocat", 0);
        
        assertTrue(result, "Should pass with zero minimum days for existing user");
    }

    @Test
    void validateGitHub_WithGitHubUrlWithPath_ShouldExtractCorrectUsername() {
        // Test that we extract just the username, not including path elements
        boolean result = service.validateGitHub("https://github.com/octocat/Hello-World", 1000);
        
        assertTrue(result, "Should extract correct username from URL with repository path");
    }

    @Test
    void validateGitHub_WithGitHubUrlWithQuery_ShouldExtractCorrectUsername() {
        // Test URL with query parameters
        boolean result = service.validateGitHub("https://github.com/octocat?tab=repositories", 1000);
        
        assertTrue(result, "Should extract correct username from URL with query parameters");
    }

    // Integration test with unrealistic minimum days requirement
    @Test
    void validateGitHub_WithRecentAccount_ShouldFailAppropriateMinimumDays() {
        // This is more of a demonstration - in practice you'd mock the HTTP calls
        // for unit tests, but this shows the full integration
        boolean result = service.validateGitHub("https://github.com/octocat", 10000); // ~27 years
        
        // octocat was created in 2011, so this should fail for 27+ years requirement
        assertFalse(result, "octocat account should not be 27+ years old (created in 2011)");
    }
}