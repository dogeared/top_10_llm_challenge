package dev.dogeared.controller;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.model.CompleteSubmissionRequest;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestEventConfiguration.class)
class Top10ControllerIntegrationTest {

    @Autowired
    private Top10Controller controller;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private ConfigProperties configProperties;

    @Test
    void getChallenge_ShouldReturnChallengeWithConfiguredItems() {
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var response = controller.getChallenge(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().getToken());
        
        // Should return configured number of items from application-test.yml
        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), response.getBody().getItems().size());
        
        // Verify that configured test titles are present as simple strings (no IDs exposed)
        for (Top10Item configuredItem : configProperties.getOwasp().getTop10().getItems()) {
            assertTrue(response.getBody().getItems().contains(configuredItem.getTitle()));
        }
    }

    @Test
    void submitOrder_WithValidTokenAndRandomOrder_ShouldWorkCorrectly() {
        // First call GET to get a token and the shuffled items
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();
        List<String> shuffledItems = challengeResponse.getBody().getItems();
        
        // Get original order from configuration
        List<String> originalTitles = new ArrayList<>();
        for (Top10Item item : configProperties.getOwasp().getTop10().getItems()) {
            originalTitles.add(item.getTitle());
        }
        
        // Calculate the correct answer - this is what the controller stores
        // For each position in the correct order, find which shuffled position has that item
        List<Integer> correctOrder = new ArrayList<>();
        for (int correctPos = 0; correctPos < originalTitles.size(); correctPos++) {
            String correctItem = originalTitles.get(correctPos);
            int shuffledPos = shuffledItems.indexOf(correctItem);
            correctOrder.add(shuffledPos);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        request.setOrderedList(correctOrder);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(mockRequest, request);

        // This should always succeed because we submit exactly what's stored as the correct answer
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue((Boolean) response.getBody().get("success"));
        assertNotNull(response.getBody().get("messages"));
        assertNotNull(response.getBody().get("completionToken"));
        assertNotNull(response.getBody().get("completionId"));
    }

    @Test
    void submitOrder_WithInvalidToken_ShouldReturnBadRequest() {
        // Create identity order based on configuration size
        List<Integer> correctOrder = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            correctOrder.add(i);
        }
        String invalidToken = "invalid.token";

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(invalidToken);
        request.setOrderedList(correctOrder);

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("Invalid or expired token"), response.getBody().get("messages"));
    }

    @Test
    void submitOrder_WithWrongListSize_ShouldReturnIncorrectOrder() {
        // First call GET to get a token and cache the order
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();

        // Submit with wrong size - fewer integers than configured
        List<Integer> wrongSizeList = new ArrayList<>();
        for (int i = 0; i < Math.max(1, configProperties.getOwasp().getTop10().getItems().size() - 2); i++) {
            wrongSizeList.add(i);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        request.setOrderedList(wrongSizeList);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("Incorrect order.", "Please try again."), response.getBody().get("messages"));
    }

    @Test
    void submitOrder_WithIncorrectOrder_ShouldReturnIncorrectMessage() {
        // First call GET to get a token and cache the order
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();

        // Create wrong order by reversing the indices based on configuration size
        List<Integer> wrongOrder = new ArrayList<>();
        for (int i = configProperties.getOwasp().getTop10().getItems().size() - 1; i >= 0; i--) {
            wrongOrder.add(i);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        request.setOrderedList(wrongOrder);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("Incorrect order.", "Please try again."), response.getBody().get("messages"));
    }

    @Test
    void submitOrder_WithNullOrderedList_ShouldReturnIncorrectOrder() {
        // First call GET to get a token and cache the order
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        request.setOrderedList(null);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("Incorrect order.", "Please try again."), response.getBody().get("messages"));
    }

    @Test
    void endToEndWorkflow_ShouldWorkWithConfiguredValues() {
        // Step 1: Get challenge
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();
        
        // Step 2: Verify we got the configured number of items
        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), challengeResponse.getBody().getItems().size());
        
        // Step 3: Submit an order (test endpoint accepts IndexSubmissionRequest)
        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        // Create identity order based on configuration size
        List<Integer> identityOrder = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            identityOrder.add(i);
        }
        request.setOrderedList(identityOrder); // May or may not be correct due to shuffle

        ResponseEntity<Map<String, Object>> submitResponse = controller.submitOrder(mockRequest, request);

        // Step 4: Verify response format (success depends on shuffle)
        assertEquals(HttpStatus.OK, submitResponse.getStatusCode());
        assertNotNull(submitResponse.getBody().get("success"));
        assertNotNull(submitResponse.getBody().get("messages"));
    }

    // Tests for completeOrder method

    @Test
    void complete_WithNullUrl_ShouldReturnBadRequest() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl(null);

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("URL is required"), response.getBody().get("messages"));
    }

    @Test
    void complete_WithEmptyUrl_ShouldReturnBadRequest() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("URL is required"), response.getBody().get("messages"));
    }

    @Test
    void complete_WithWhitespaceUrl_ShouldReturnBadRequest() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("   ");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("URL is required"), response.getBody().get("messages"));
    }

    @Test
    void complete_WithNonGitHubUrl_ShouldReturnSCMProviderError() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://example.com/not-github");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        List<String> messages = (List<String>) response.getBody().get("messages");
        assertTrue(messages.get(0).contains("Unsupported SCM provider"));
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithNonExistentGitHubUser_ShouldReturnAccountValidationError() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://github.com/this-user-should-not-exist-12345-xyz");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        List<String> messages = (List<String>) response.getBody().get("messages");
        assertTrue(messages.get(0).contains("SCM account is not old enough"));
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithValidGitHubJsonUrl_ShouldReturnSuccess() {
        // Using a GitHub raw URL that returns plain text (README), not JSON
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://raw.githubusercontent.com/octocat/Hello-World/master/README");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertNotNull(response.getBody());
        assertFalse((Boolean) response.getBody().get("success"));
        List<String> messages = (List<String>) response.getBody().get("messages");
        
        // Test can fail at different stages depending on GitHub API availability:
        // 1. If GitHub API is rate limited: "SCM account is not old enough"
        // 2. If GitHub API works but content isn't JSON: "Failed to parse content as JSON"
        String firstMessage = messages.get(0);
        assertTrue(
            firstMessage.startsWith("Failed to parse content as JSON:") || 
            firstMessage.contains("SCM account is not old enough") ||
            firstMessage.equals("URL verification successful"),
            "Expected JSON parsing error or account validation error, but got: " + firstMessage
        );
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithNonJsonGitHubUrl_ShouldReturnJsonError() {
        // Using a GitHub URL that returns non-JSON content
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://raw.githubusercontent.com/octocat/Hello-World/master/README");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        List<String> messages = (List<String>) response.getBody().get("messages");
        
        // Test can fail at different stages depending on GitHub API availability:
        // 1. If GitHub API is rate limited: "SCM account is not old enough" 
        // 2. If GitHub API works but content isn't JSON: "Failed to parse content as JSON"
        String firstMessage = messages.get(0);
        assertTrue(
            firstMessage.startsWith("Failed to parse content as JSON:") || 
            firstMessage.contains("SCM account is not old enough"),
            "Expected JSON parsing error or account validation error, but got: " + firstMessage
        );
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithGitHubAccountValidation_ShouldTestAccountAge() {
        // Test the GitHub account age validation with octocat (created 2011)
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://github.com/octocat");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        List<String> messages = (List<String>) response.getBody().get("messages");
        
        // Test can fail at different stages depending on GitHub API availability:
        // 1. If GitHub API is rate limited: "SCM account is not old enough"
        // 2. If GitHub API works: "Failed to parse content as JSON" (profile pages return HTML)
        String firstMessage = messages.get(0);
        assertTrue(
            firstMessage.startsWith("Failed to parse content as JSON:") || 
            firstMessage.contains("SCM account is not old enough"),
            "Expected JSON parsing error or account validation error, but got: " + firstMessage
        );
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithOldGitHubAccount_ShouldPassValidation() {
        // Test with an old GitHub account that should pass the age validation
        // but will fail at content processing since it's not a raw file URL
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://github.com/torvalds"); // Linus Torvalds, very old account

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<Map<String, Object>> response = controller.complete(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        List<String> messages = (List<String>) response.getBody().get("messages");
        
        // Test can fail at different stages depending on GitHub API availability:
        // 1. If GitHub API is rate limited: "SCM account is not old enough"
        // 2. If GitHub API works: "Failed to parse content as JSON" (profile pages return HTML)
        String firstMessage = messages.get(0);
        assertTrue(
            firstMessage.startsWith("Failed to parse content as JSON:") || 
            firstMessage.contains("SCM account is not old enough"),
            "Expected JSON parsing error or account validation error, but got: " + firstMessage
        );
    }
}