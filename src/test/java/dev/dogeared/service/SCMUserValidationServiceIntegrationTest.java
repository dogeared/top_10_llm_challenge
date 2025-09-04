package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class SCMUserValidationServiceIntegrationTest {

    @Autowired
    private SCMUserValidationService service;

    @Test
    void validateGitHub_WithOctocatAccount_ShouldValidateCorrectly() {
        // Test with GitHub's official mascot account (created March 20, 2011)
        // This is a known stable account for testing
        
        // Should pass for reasonable requirements
        assertTrue(service.validateGitHub("https://github.com/octocat", 30), 
                   "octocat account should be older than 30 days");
        
        assertTrue(service.validateGitHub("https://github.com/octocat", 365), 
                   "octocat account should be older than 1 year");
        
        assertTrue(service.validateGitHub("https://github.com/octocat", 3650), 
                   "octocat account should be older than 10 years");
    }

    @Test
    void validateGitHub_WithVariousUrlFormats_ShouldWork() {
        // Test different URL formats all pointing to the same user
        String[] urls = {
            "https://github.com/octocat",
            "https://github.com/octocat/",
            "https://github.com/octocat/Hello-World",
            "https://raw.githubusercontent.com/octocat/Hello-World/master/README"
        };

        for (String url : urls) {
            assertTrue(service.validateGitHub(url, 30), 
                      "Should work with URL format: " + url);
        }
    }

    @Test
    void validateGitHub_WithNonExistentUser_ShouldReturnFalse() {
        // Use a very unlikely username
        String nonExistentUrl = "https://github.com/this-user-should-not-exist-12345-xyz";
        
        assertFalse(service.validateGitHub(nonExistentUrl, 1), 
                   "Non-existent user should return false");
    }

    @Test
    void validateGitHub_WithUnreasonableRequirements_ShouldFail() {
        // Even the oldest GitHub accounts won't meet this requirement
        assertFalse(service.validateGitHub("https://github.com/octocat", 10000), 
                   "Should fail for unrealistic age requirements");
    }

    @Test
    void validateGitHub_EdgeCases_ShouldHandleGracefully() {
        // Test various edge cases
        
        // Invalid URL formats
        assertFalse(service.validateGitHub("not-a-url", 30));
        assertFalse(service.validateGitHub("https://example.com/user", 30));
        assertFalse(service.validateGitHub("https://github.com/", 30));
        
        // Zero minimum days should work for any existing user
        assertTrue(service.validateGitHub("https://github.com/octocat", 0));
    }
}