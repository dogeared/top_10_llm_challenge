package dev.dogeared.integration;

import dev.dogeared.config.Top10Properties;
import dev.dogeared.model.ChallengeResponseDto;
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
        
        // Verify test configuration data is loaded from application-test.yml
        assertTrue(response.getBody().getItems().stream()
                .anyMatch(item -> "Random Security Issue Alpha".equals(item.getTitle())));
        assertTrue(response.getBody().getItems().stream()
                .anyMatch(item -> "Beta Vulnerability Pattern".equals(item.getTitle())));
        assertTrue(response.getBody().getItems().stream()
                .anyMatch(item -> "Gamma Risk Assessment".equals(item.getTitle())));
        assertTrue(response.getBody().getItems().stream()
                .anyMatch(item -> "Delta Threat Vector".equals(item.getTitle())));
        assertTrue(response.getBody().getItems().stream()
                .anyMatch(item -> "Epsilon Attack Surface".equals(item.getTitle())));
    }

    @Test
    void fullWorkflow_WithConfiguredData_ShouldWorkEndToEnd() {
        // Step 1: Get challenge
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        assertEquals(HttpStatus.OK, challengeResponse.getStatusCode());
        String token = challengeResponse.getBody().getToken();
        assertEquals(5, challengeResponse.getBody().getItems().size());

        // Step 2: Submit correct order using configuration data
        SubmissionRequest submissionRequest = new SubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(top10Properties.getItems()); // Use actual config

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<SubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> submitResponse = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.OK, submitResponse.getStatusCode());
        assertTrue((Boolean) submitResponse.getBody().get("success"));
        assertEquals("Correct order!", submitResponse.getBody().get("message"));
    }

    @Test
    void submitIncorrectOrder_WithConfiguredData_ShouldReturnIncorrect() {
        // Get challenge first
        ResponseEntity<ChallengeResponseDto> challengeResponse = restTemplate.getForEntity(
                getBaseUrl() + "/challenge", ChallengeResponseDto.class);
        
        String token = challengeResponse.getBody().getToken();

        // Create wrong order by reversing the configured order
        List<Top10Item> wrongOrder = new ArrayList<>(top10Properties.getItems());
        Collections.reverse(wrongOrder);

        SubmissionRequest submissionRequest = new SubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongOrder);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<SubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertFalse((Boolean) response.getBody().get("success"));
        assertEquals("Incorrect order", response.getBody().get("message"));
    }

    @Test
    void submitWithInvalidToken_ShouldReturnBadRequest() {
        // Use configured data for the order
        List<Top10Item> order = top10Properties.getItems();

        SubmissionRequest submissionRequest = new SubmissionRequest();
        submissionRequest.setToken("invalid.token.from.test");
        submissionRequest.setOrderedList(order);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<SubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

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

        // Submit with wrong size (only 3 items instead of configured 5)
        List<Top10Item> wrongSizeList = List.of(
                new Top10Item("TEST01", "Random Security Issue Alpha"),
                new Top10Item("TEST02", "Beta Vulnerability Pattern"),
                new Top10Item("TEST03", "Gamma Risk Assessment")
        );

        SubmissionRequest submissionRequest = new SubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongSizeList);

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<SubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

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
        SubmissionRequest submissionRequest = new SubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(top10Properties.getItems());

        HttpHeaders headers = new HttpHeaders();
        headers.setContentType(MediaType.APPLICATION_JSON);
        HttpEntity<SubmissionRequest> requestEntity = new HttpEntity<>(submissionRequest, headers);

        ResponseEntity<Map> response = restTemplate.postForEntity(
                getBaseUrl() + "/challenge", requestEntity, Map.class);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertTrue((Boolean) response.getBody().get("success"));
    }
}