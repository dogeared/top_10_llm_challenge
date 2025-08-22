package dev.dogeared.integration;

import dev.dogeared.config.Top10Properties;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.SubmissionRequest;
import dev.dogeared.model.Top10Item;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.*;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
class WebIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private Top10Properties top10Properties;

    private String getBaseUrl() {
        return "http://localhost:" + port + "/api";
    }

    @Test
    void getChallenge_ShouldReturnConfiguredTestData() {
        ResponseEntity<ChallengeResponseDto> response = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().getToken());
        
        // Should return 5 items as configured in application-test.yml
        assertEquals(5, response.getBody().getItems().size());
        
        // Verify test configuration data is loaded from application-test.yml as simple strings
        assertTrue(response.getBody().getItems().contains("Random Security Issue Alpha"));
        assertTrue(response.getBody().getItems().contains("Beta Vulnerability Pattern"));
        assertTrue(response.getBody().getItems().contains("Gamma Risk Assessment"));
        assertTrue(response.getBody().getItems().contains("Delta Threat Vector"));
        assertTrue(response.getBody().getItems().contains("Epsilon Attack Surface"));
    }

    @Test
    void fullWorkflow_WithConfiguredData_ShouldWorkEndToEnd() {
        // Step 1: Get challenge
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        assertEquals(HttpStatus.OK, challengeResponse.getStatusCode());
        String token = challengeResponse.getBody().getToken();
        assertEquals(5, challengeResponse.getBody().getItems().size());

        // Step 2: Submit index order (may or may not be correct due to shuffle)
        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(Arrays.asList(0, 1, 2, 3, 4)); // Identity order

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> submitResponse = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        // Response format should be correct (success depends on shuffle)
        assertEquals(HttpStatus.OK, submitResponse.getStatusCode());
        assertNotNull(submitResponse.getBody().get("success"));
        assertNotNull(submitResponse.getBody().get("message"));
    }

    @Test
    void submitIncorrectOrder_WithConfiguredData_ShouldReturnIncorrect() {
        // Get challenge first
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Create wrong order by reversing the indices
        List<Integer> wrongOrder = Arrays.asList(4, 3, 2, 1, 0);

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongOrder);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Incorrect order", response.getBody().get("message"));
    }

    @Test
    void submitWithInvalidToken_ShouldReturnBadRequest() {
        // Use integer array for the order
        List<Integer> order = Arrays.asList(0, 1, 2, 3, 4);

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken("invalid.token.from.test");
        submissionRequest.setOrderedList(order);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Invalid or expired token", response.getBody().get("message"));
    }

    @Test
    void submitWithWrongListSize_ShouldReturnBadRequest() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Submit with wrong size (only 3 integers instead of configured 5)
        List<Integer> wrongSizeList = Arrays.asList(0, 1, 2);

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongSizeList);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Invalid list size", response.getBody().get("message"));
    }

    @Test
    void tokenConfiguration_ShouldUseTestValues() {
        // This test verifies that the token configuration (1500ms validity) is being used
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Token should be valid immediately (within the 1500ms configured validity)
        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(Arrays.asList(0, 1, 2, 3, 4));

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody().get("success"));
    }

    @Test
    void submitCorrectOrder_WithKnownConfiguration_ShouldReturnSuccess() {
        // Get challenge response to understand the shuffled order
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();
        List<String> shuffledItems = challengeResponse.getBody().getItems();
        
        // Get original order from configuration
        List<String> originalTitles = new ArrayList<>();
        for (Top10Item item : top10Properties.getItems()) {
            originalTitles.add(item.getTitle());
        }
        
        // Calculate the cached order - this is what the controller stores
        // It's the original indices of the shuffled items
        List<Integer> cachedOrder = new ArrayList<>();
        for (String shuffledItem : shuffledItems) {
            int originalIndex = originalTitles.indexOf(shuffledItem);
            cachedOrder.add(originalIndex);
        }
        
        // Submit the cached order (since validation is: cachedOrder.equals(request.getOrderedList()))
        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(cachedOrder);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        // This should always succeed because we submit exactly what's cached
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue((Boolean) response.getBody().get("success"));
        assertEquals("Correct order!", response.getBody().get("message"));
    }
}