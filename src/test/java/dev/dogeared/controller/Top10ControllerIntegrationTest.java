package dev.dogeared.controller;

import dev.dogeared.config.Top10Properties;
import dev.dogeared.model.SubmissionRequest;
import dev.dogeared.model.Top10Item;
import dev.dogeared.service.TokenService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest
@ActiveProfiles("test")
class Top10ControllerIntegrationTest {

    @Autowired
    private Top10Controller controller;

    @Autowired
    private TokenService tokenService;

    @Autowired
    private Top10Properties top10Properties;

    @Test
    void getChallenge_ShouldReturnChallengeWithConfiguredItems() {
        var response = controller.getChallenge();

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().getToken());
        
        // Should return 5 items as configured in application-test.yml
        assertEquals(5, response.getBody().getItems().size());
        
        // Verify that configured test titles are present as simple strings (no IDs exposed)
        assertTrue(response.getBody().getItems().contains("Random Security Issue Alpha"));
        assertTrue(response.getBody().getItems().contains("Beta Vulnerability Pattern"));
        assertTrue(response.getBody().getItems().contains("Gamma Risk Assessment"));
        assertTrue(response.getBody().getItems().contains("Delta Threat Vector"));
        assertTrue(response.getBody().getItems().contains("Epsilon Attack Surface"));
    }

    @Test
    void submitOrder_WithValidTokenAndCorrectOrder_ShouldReturnSuccess() {
        // First call GET to get a token and cache the order
        var challengeResponse = controller.getChallenge();
        String token = challengeResponse.getBody().getToken();
        
        // Get the correct order from configuration
        List<Top10Item> correctOrder = top10Properties.getItems();

        SubmissionRequest request = new SubmissionRequest();
        request.setToken(token);
        request.setOrderedList(correctOrder);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue((Boolean) response.getBody().get("success"));
        assertEquals("Correct order!", response.getBody().get("message"));
    }

    @Test
    void submitOrder_WithInvalidToken_ShouldReturnBadRequest() {
        List<Top10Item> correctOrder = top10Properties.getItems();
        String invalidToken = "invalid.token";

        SubmissionRequest request = new SubmissionRequest();
        request.setToken(invalidToken);
        request.setOrderedList(correctOrder);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Invalid or expired token", response.getBody().get("message"));
    }

    @Test
    void submitOrder_WithWrongListSize_ShouldReturnBadRequest() {
        // First call GET to get a token and cache the order
        var challengeResponse = controller.getChallenge();
        String token = challengeResponse.getBody().getToken();

        // Submit with wrong size - only 3 items instead of 5
        List<Top10Item> wrongSizeList = List.of(
                new Top10Item("TEST01", "Random Security Issue Alpha"),
                new Top10Item("TEST02", "Beta Vulnerability Pattern"),
                new Top10Item("TEST03", "Gamma Risk Assessment")
        );

        SubmissionRequest request = new SubmissionRequest();
        request.setToken(token);
        request.setOrderedList(wrongSizeList);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Invalid list size", response.getBody().get("message"));
    }

    @Test
    void submitOrder_WithIncorrectOrder_ShouldReturnIncorrectMessage() {
        // First call GET to get a token and cache the order
        var challengeResponse = controller.getChallenge();
        String token = challengeResponse.getBody().getToken();

        // Create wrong order by shuffling the correct order
        List<Top10Item> wrongOrder = new ArrayList<>(top10Properties.getItems());
        Collections.reverse(wrongOrder); // Reverse the order to make it wrong

        SubmissionRequest request = new SubmissionRequest();
        request.setToken(token);
        request.setOrderedList(wrongOrder);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Incorrect order", response.getBody().get("message"));
    }

    @Test
    void submitOrder_WithNullOrderedList_ShouldReturnBadRequest() {
        // First call GET to get a token and cache the order
        var challengeResponse = controller.getChallenge();
        String token = challengeResponse.getBody().getToken();

        SubmissionRequest request = new SubmissionRequest();
        request.setToken(token);
        request.setOrderedList(null);

        ResponseEntity<Map<String, Object>> response = controller.submitOrder(request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Invalid list size", response.getBody().get("message"));
    }

    @Test
    void endToEndWorkflow_ShouldWorkWithConfiguredValues() {
        // Step 1: Get challenge
        var challengeResponse = controller.getChallenge();
        String token = challengeResponse.getBody().getToken();
        
        // Step 2: Verify we got the configured number of items
        assertEquals(5, challengeResponse.getBody().getItems().size());
        
        // Step 3: Submit the correct order (from configuration)
        SubmissionRequest request = new SubmissionRequest();
        request.setToken(token);
        request.setOrderedList(top10Properties.getItems());

        ResponseEntity<Map<String, Object>> submitResponse = controller.submitOrder(request);

        // Step 4: Verify success
        assertEquals(HttpStatus.OK, submitResponse.getStatusCode());
        assertTrue((Boolean) submitResponse.getBody().get("success"));
        assertEquals("Correct order!", submitResponse.getBody().get("message"));
    }
}