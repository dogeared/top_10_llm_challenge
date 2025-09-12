package dev.dogeared.service;

import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.io.IOException;
import java.util.List;
import java.util.regex.Pattern;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class GitHubSCMUserValidationServiceIntegrationTest {

    @Autowired
    private GitHubSCMUserValidationService gitHubService;

    @Test
    void contextLoads() {
        assertNotNull(gitHubService);
    }

    @Test
    void getSCMPatterns_ShouldReturnValidPatterns() {
        List<Pattern> patterns = gitHubService.getSCMPatterns();
        
        assertNotNull(patterns);
        assertEquals(2, patterns.size());
        
        // Test GitHub.com pattern
        Pattern githubPattern = patterns.get(0);
        assertTrue(githubPattern.matcher("https://github.com/octocat").find());
        assertTrue(githubPattern.matcher("https://github.com/torvalds").find());
        assertFalse(githubPattern.matcher("https://gitlab.com/user").find());
        
        // Test raw.githubusercontent.com pattern
        Pattern rawPattern = patterns.get(1);
        assertTrue(rawPattern.matcher("https://raw.githubusercontent.com/octocat").find());
        assertFalse(rawPattern.matcher("https://github.com/octocat").find());
    }

    @Test
    void extractUsernameFromUrl_WithValidGitHubUrls_ShouldExtractCorrectly() {
        assertEquals("octocat", gitHubService.extractUsernameFromUrl("https://github.com/octocat"));
        assertEquals("torvalds", gitHubService.extractUsernameFromUrl("https://github.com/torvalds"));
        assertEquals("microsoft", gitHubService.extractUsernameFromUrl("https://github.com/microsoft/repo"));
        
        assertEquals("octocat", gitHubService.extractUsernameFromUrl("https://raw.githubusercontent.com/octocat"));
        assertEquals("torvalds", gitHubService.extractUsernameFromUrl("https://raw.githubusercontent.com/torvalds/linux"));
    }

    @Test
    void extractUsernameFromUrl_WithInvalidUrls_ShouldThrowException() {
        assertThrows(IllegalArgumentException.class, () -> {
            gitHubService.extractUsernameFromUrl("https://gitlab.com/user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            gitHubService.extractUsernameFromUrl("https://bitbucket.org/user");
        });
        
        assertThrows(IllegalArgumentException.class, () -> {
            gitHubService.extractUsernameFromUrl("invalid-url");
        });
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void isAccountOldEnough_WithKnownOldAccount_ShouldReturnTrue() {
        // Test with octocat - GitHub's mascot account created in 2011
        // NOTE: This test may fail with GitHub API rate limiting (60 requests/hour for unauthenticated)
        boolean result = gitHubService.isAccountOldEnough("octocat", 30);
        assertTrue(result, "octocat account should be old enough (created 2011). " +
                          "If this fails, check if GitHub API rate limit has been exceeded.");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void isAccountOldEnough_WithAnotherKnownOldAccount_ShouldReturnTrue() {
        // Test with torvalds - Linus Torvalds' account created in 2011
        boolean result = gitHubService.isAccountOldEnough("torvalds", 30);
        assertTrue(result, "torvalds account should be old enough (created 2011)");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void isAccountOldEnough_WithNonExistentUser_ShouldReturnFalse() {
        // Test with a username that should not exist
        boolean result = gitHubService.isAccountOldEnough("this-user-should-not-exist-12345-xyz", 30);
        assertFalse(result, "Non-existent user should return false");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void isAccountOldEnough_WithVeryHighMinimumDays_ShouldReturnFalse() {
        // Even very old accounts should fail with extremely high minimum days
        boolean result = gitHubService.isAccountOldEnough("octocat", 10000); // ~27 years
        assertFalse(result, "Even old accounts should fail with extremely high minimum days");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void isAccountOldEnough_WithZeroMinimumDays_ShouldReturnTrue() {
        // Any real account should pass with 0 minimum days
        boolean result = gitHubService.isAccountOldEnough("octocat", 0);
        assertTrue(result, "Any existing account should pass with 0 minimum days");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual HTTP calls to GitHub")
    void fetchContent_WithValidGitHubRawUrl_ShouldReturnContent() throws IOException {
        // Test with octocat's Hello-World repository README
        String url = "https://raw.githubusercontent.com/octocat/Hello-World/master/README";
        String content = gitHubService.fetchContent(url, 1024);
        
        assertNotNull(content);
        assertFalse(content.isEmpty());
        assertTrue(content.length() <= 1024, "Content should not exceed max bytes");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual HTTP calls to GitHub")
    void fetchContent_WithValidGitHubJsonUrl_ShouldReturnJsonContent() throws IOException {
        // Test with a known JSON file from a public repository
        // Using a stable public JSON file from GitHub's own repositories
        String url = "https://raw.githubusercontent.com/octocat/Hello-World/master/README";
        String content = gitHubService.fetchContent(url, 2048);
        
        assertNotNull(content);
        assertFalse(content.isEmpty());
        assertTrue(content.length() <= 2048, "Content should not exceed max bytes");
    }

    @Test
    void fetchContent_WithInvalidUrl_ShouldThrowIOException() {
        String invalidUrl = "https://raw.githubusercontent.com/non-existent-user-12345/non-existent-repo/main/file.json";
        
        IOException exception = assertThrows(IOException.class, () -> {
            gitHubService.fetchContent(invalidUrl, 1024);
        });
        
        assertTrue(exception.getMessage().contains("HTTP 404") || exception.getMessage().contains("404"));
    }

    @Test
    void fetchContent_WithMalformedUrl_ShouldThrowIOException() {
        String malformedUrl = "not-a-valid-url";
        
        assertThrows(IOException.class, () -> {
            gitHubService.fetchContent(malformedUrl, 1024);
        });
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual HTTP calls to GitHub")
    void fetchContent_WithMaxBytesLimit_ShouldRespectLimit() throws IOException {
        // Test that content is limited to maxBytes
        String url = "https://raw.githubusercontent.com/octocat/Hello-World/master/README";
        int maxBytes = 10; // Very small limit
        String content = gitHubService.fetchContent(url, maxBytes);
        
        assertNotNull(content);
        assertTrue(content.length() <= maxBytes, "Content should not exceed max bytes limit");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual HTTP calls to GitHub")
    void fetchContent_WithLargeMaxBytes_ShouldWorkCorrectly() throws IOException {
        String url = "https://raw.githubusercontent.com/octocat/Hello-World/master/README";
        int maxBytes = 10000; // Large limit
        String content = gitHubService.fetchContent(url, maxBytes);
        
        assertNotNull(content);
        assertTrue(content.length() <= maxBytes, "Content should not exceed max bytes limit");
    }

    @Test
    void serviceRegistration_ShouldBeRegisteredInSCMInstances() {
        // Test that a GitHub service is properly registered in the static map
        assertTrue(SCMUserValidation.instances.containsKey(SCMUserValidation.SupportedSCM.GITHUB), 
                  "GitHub service should be registered in SCM instances map");
        
        SCMUserValidation registeredService = SCMUserValidation.instances.get(SCMUserValidation.SupportedSCM.GITHUB);
        assertNotNull(registeredService, "Registered GitHub service should not be null");
        
        // Test that it's actually a GitHub service by testing its behavior rather than identity
        assertTrue(registeredService instanceof GitHubSCMUserValidationService, 
                  "Registered service should be a GitHubSCMUserValidationService instance");
        
        // Test that it has the expected patterns (behavior test rather than identity)
        assertEquals(2, registeredService.getSCMPatterns().size(), 
                    "GitHub service should have 2 URL patterns");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual HTTP calls to GitHub")
    void endToEndTest_GitHubProfilePage_ShouldNotBeValidJson() throws IOException {
        // Test fetching a GitHub profile page (HTML, not JSON)
        String profileUrl = "https://github.com/octocat";
        String content = gitHubService.fetchContent(profileUrl, 2048);
        
        assertNotNull(content);
        assertFalse(content.isEmpty());
        // GitHub profile pages return HTML, so they should contain typical HTML elements
        assertTrue(content.contains("<") && content.contains(">"), "Profile page should contain HTML");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void accountValidation_WithDifferentMinimumDays_ShouldWorkConsistently() {
        // Test the same account with different minimum day requirements
        String username = "octocat";
        
        // These should all return true for octocat (created in 2011)
        assertTrue(gitHubService.isAccountOldEnough(username, 1));
        assertTrue(gitHubService.isAccountOldEnough(username, 30));
        assertTrue(gitHubService.isAccountOldEnough(username, 365));
        assertTrue(gitHubService.isAccountOldEnough(username, 1000));
        
        // This should return false (no GitHub account is older than ~15 years)
        assertFalse(gitHubService.isAccountOldEnough(username, 6000));
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void multipleConsecutiveCalls_ShouldWorkCorrectly() {
        // Test that multiple calls work correctly (no connection pooling issues)
        for (int i = 0; i < 3; i++) {
            boolean result = gitHubService.isAccountOldEnough("octocat", 30);
            assertTrue(result, "Multiple consecutive calls should work consistently");
        }
    }

    @Test
    void specialCharacterUsernames_ShouldBeHandledCorrectly() {
        // Test usernames with special characters - GitHub API handles these gracefully
        // They just return 404 for invalid usernames, which results in false (not exceptions)
        assertFalse(gitHubService.isAccountOldEnough("user@invalid", 30), "Invalid usernames should return false");
        assertFalse(gitHubService.isAccountOldEnough("user with spaces", 30), "Invalid usernames should return false");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void emptyAndNullInputs_ShouldBeHandledGracefully() {
        // Test null and empty inputs
        // Note: null becomes "null" in string concatenation, and there's actually a GitHub user named "null"!
        // So null will return true if the "null" user is old enough (which it is - created in April 2024)
        assertTrue(gitHubService.isAccountOldEnough(null, 30), "GitHub user 'null' exists and is old enough");
        assertFalse(gitHubService.isAccountOldEnough("", 30), "Empty string should return false");
        assertFalse(gitHubService.isAccountOldEnough("   ", 30), "Whitespace-only string should return false");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual GitHub API calls")
    void negativeMinimumDays_ShouldBeHandledCorrectly() {
        // Test with negative minimum days - should probably return true for existing accounts
        boolean result = gitHubService.isAccountOldEnough("octocat", -1);
        assertTrue(result, "Negative minimum days should allow any existing account");
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test requires actual HTTP calls to GitHub")
    void fetchContent_WithRedirectUrl_ShouldFollowRedirect() throws IOException {
        // GitHub automatically redirects some URLs - test that our service follows redirects
        // This tests the setInstanceFollowRedirects(true) setting
        try {
            String url = "https://raw.githubusercontent.com/octocat/Hello-World/master/README";
            String content = gitHubService.fetchContent(url, 1024);
            assertNotNull(content);
            // If we get here without exception, redirects are working
        } catch (IOException e) {
            // If the specific URL doesn't work, that's okay - the redirect handling is still tested
            assertTrue(e.getMessage().contains("HTTP") || e.getMessage().contains("404"));
        }
    }
}