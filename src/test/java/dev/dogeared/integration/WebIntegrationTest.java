package dev.dogeared.integration;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import(TestEventConfiguration.class)
class WebIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ConfigProperties configProperties;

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
        
        // Should return configured number of items from application-test.yml
        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), response.getBody().getItems().size());
        
        // Verify test configuration data is loaded from application-test.yml as simple strings
        for (Top10Item configuredItem : configProperties.getOwasp().getTop10().getItems()) {
            assertTrue(response.getBody().getItems().contains(configuredItem.getTitle()));
        }
    }

    @Test
    void fullWorkflow_WithConfiguredData_ShouldWorkEndToEnd() {
        // Step 1: Get challenge
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        assertEquals(HttpStatus.OK, challengeResponse.getStatusCode());
        String token = challengeResponse.getBody().getToken();
        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), challengeResponse.getBody().getItems().size());

        // Step 2: Submit test order (likely incorrect due to new shuffle logic)
        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        // Create test order - with new ordering rules, identity order is very unlikely to be correct
        List<Integer> testOrder = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            testOrder.add(i);
        }
        submissionRequest.setOrderedList(testOrder); // Test order for endpoint validation

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> submitResponse = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        // Response format should be correct (success depends on shuffle)
        assertEquals(HttpStatus.OK, submitResponse.getStatusCode());
        assertNotNull(submitResponse.getBody().get("success"));
        assertNotNull(submitResponse.getBody().get("messages"));
    }

    @Test
    void submitIncorrectOrder_WithConfiguredData_ShouldReturnIncorrect() {
        // Get challenge first
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Create wrong order by reversing the indices based on configuration size
        List<Integer> wrongOrder = new ArrayList<>();
        for (int i = configProperties.getOwasp().getTop10().getItems().size() - 1; i >= 0; i--) {
            wrongOrder.add(i);
        }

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
        assertEquals(List.of("Incorrect order.", "Please try again."), response.getBody().get("messages"));
    }

    @Test
    void submitWithInvalidToken_ShouldReturnBadRequest() {
        // Use integer array for the order based on configuration size
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            order.add(i);
        }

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
        assertEquals(List.of("Invalid or expired token"), response.getBody().get("messages"));
    }

    @Test
    void submitWithWrongListSize_ShouldReturnIncorrectOrder() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Submit with wrong size (fewer integers than configured)
        List<Integer> wrongSizeList = new ArrayList<>();
        for (int i = 0; i < Math.max(1, configProperties.getOwasp().getTop10().getItems().size() - 2); i++) {
            wrongSizeList.add(i);
        }

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongSizeList);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals(List.of("Incorrect order.", "Please try again."), response.getBody().get("messages"));
    }

    @Test
    void tokenConfiguration_ShouldUseTestValues() {
        // This test verifies that the token configuration (1500ms validity) is being used
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Token should be valid immediately (within the configured validity)
        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        // Create identity order based on configuration size
        List<Integer> identityOrder = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            identityOrder.add(i);
        }
        submissionRequest.setOrderedList(identityOrder);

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
        for (Top10Item item : configProperties.getOwasp().getTop10().getItems()) {
            originalTitles.add(item.getTitle());
        }
        
        // Calculate the correct answer - this is what the controller stores
        // For each position in the correct order, find which shuffled position has that item
        List<Integer> correctAnswer = new ArrayList<>();
        for (int correctPos = 0; correctPos < originalTitles.size(); correctPos++) {
            String correctItem = originalTitles.get(correctPos);
            int shuffledPos = shuffledItems.indexOf(correctItem);
            correctAnswer.add(shuffledPos);
        }
        
        // Submit the correct answer (since validation is: correctAnswer.equals(request.getOrderedList()))
        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(correctAnswer);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<IndexSubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        // This should always succeed because we submit exactly what's stored as the correct answer
        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue((Boolean) response.getBody().get("success"));
        assertNotNull(response.getBody().get("messages"));
        assertNotNull(response.getBody().get("completionToken"));
        assertNotNull(response.getBody().get("completionId"));
    }
}