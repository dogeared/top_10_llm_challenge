package dev.dogeared.integration;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.config.TestSecurityConfig;
import dev.dogeared.model.ChallengeResponseDto;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
@ActiveProfiles("test")
@Import({TestEventConfiguration.class, TestSecurityConfig.class})
class WebIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private ConfigProperties configProperties;

    private RestClient restClient;

    @BeforeEach
    void setUp() {
        restClient = RestClient.builder()
            .baseUrl("http://localhost:" + port + "/api")
            .defaultStatusHandler(s -> true, (req, res) -> {})
            .build();
    }

    private ResponseEntity<ChallengeResponseDto> getChallenge() {
        return restClient.get()
            .uri("/owasp-ordering")
            .retrieve()
            .toEntity(ChallengeResponseDto.class);
    }

    private ResponseEntity<String> submitOrder(IndexSubmissionRequest body) {
        return restClient.post()
            .uri("/owasp-ordering")
            .contentType(MediaType.APPLICATION_JSON)
            .body(body)
            .retrieve()
            .toEntity(String.class);
    }

    @Test
    void getChallenge_ShouldReturnConfiguredTestData() {
        ResponseEntity<ChallengeResponseDto> response = getChallenge();

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertNotNull(response.getBody().getToken());

        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), response.getBody().getItems().size());

        for (Top10Item configuredItem : configProperties.getOwasp().getTop10().getItems()) {
            assertTrue(response.getBody().getItems().contains(configuredItem.getTitle()));
        }
    }

    @Test
    void fullWorkflow_WithConfiguredData_ShouldWorkEndToEnd() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = getChallenge();

        assertEquals(200, challengeResponse.getStatusCode().value());
        String token = challengeResponse.getBody().getToken();
        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), challengeResponse.getBody().getItems().size());

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        List<Integer> testOrder = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            testOrder.add(i);
        }
        submissionRequest.setOrderedList(testOrder);

        ResponseEntity<String> submitResponse = submitOrder(submissionRequest);

        assertNotNull(submitResponse.getBody());
        HttpStatusCode status = submitResponse.getStatusCode();
        assertTrue(status.value() == 200 || status.value() == 400);
    }

    @Test
    void submitIncorrectOrder_WithConfiguredData_ShouldReturnIncorrect() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = getChallenge();
        String token = challengeResponse.getBody().getToken();
        List<String> presentedTitles = challengeResponse.getBody().getItems();

        // The server shuffles the presented order per request, so a fixed
        // submission (e.g. reversed indices) is flaky: ~1/n! of shuffles make
        // that fixed order the CORRECT one, and the test then gets 200 instead
        // of 400. Instead, derive the correct order for THIS challenge from the
        // presented titles, then swap two positions so the submission is
        // deterministically wrong.
        List<Integer> wrongOrder = new ArrayList<>();
        for (Top10Item correctItem : configProperties.getOwasp().getTop10().getItems()) {
            wrongOrder.add(presentedTitles.indexOf(correctItem.getTitle()));
        }
        // Indices are a permutation of distinct values, so swapping any two
        // positions guarantees a different (incorrect) order.
        Collections.swap(wrongOrder, 0, 1);

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongOrder);

        ResponseEntity<String> response = submitOrder(submissionRequest);

        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("Incorrect order"));
    }

    @Test
    void submitWithInvalidToken_ShouldReturnBadRequest() {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            order.add(i);
        }

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken("invalid.token.from.test");
        submissionRequest.setOrderedList(order);

        ResponseEntity<String> response = submitOrder(submissionRequest);

        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("Invalid or expired token"));
    }

    @Test
    void submitWithWrongListSize_ShouldReturnIncorrectOrder() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = getChallenge();
        String token = challengeResponse.getBody().getToken();

        List<Integer> wrongSizeList = new ArrayList<>();
        for (int i = 0; i < Math.max(1, configProperties.getOwasp().getTop10().getItems().size() - 2); i++) {
            wrongSizeList.add(i);
        }

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(wrongSizeList);

        ResponseEntity<String> response = submitOrder(submissionRequest);

        assertEquals(400, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("Incorrect order"));
    }

    @Test
    void tokenConfiguration_ShouldUseTestValues() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = getChallenge();
        String token = challengeResponse.getBody().getToken();

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        List<Integer> identityOrder = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            identityOrder.add(i);
        }
        submissionRequest.setOrderedList(identityOrder);

        ResponseEntity<String> response = submitOrder(submissionRequest);

        assertNotNull(response.getBody());
        HttpStatusCode status = response.getStatusCode();
        assertTrue(status.value() == 200 || status.value() == 400);
    }

    @Test
    void submitCorrectOrder_WithKnownConfiguration_ShouldReturnSuccess() {
        ResponseEntity<ChallengeResponseDto> challengeResponse = getChallenge();
        String token = challengeResponse.getBody().getToken();
        List<String> shuffledItems = challengeResponse.getBody().getItems();

        List<String> originalTitles = new ArrayList<>();
        for (Top10Item item : configProperties.getOwasp().getTop10().getItems()) {
            originalTitles.add(item.getTitle());
        }

        List<Integer> correctAnswer = new ArrayList<>();
        for (int correctPos = 0; correctPos < originalTitles.size(); correctPos++) {
            String correctItem = originalTitles.get(correctPos);
            int shuffledPos = shuffledItems.indexOf(correctItem);
            correctAnswer.add(shuffledPos);
        }

        IndexSubmissionRequest submissionRequest = new IndexSubmissionRequest();
        submissionRequest.setToken(token);
        submissionRequest.setOrderedList(correctAnswer);

        ResponseEntity<String> response = submitOrder(submissionRequest);

        assertEquals(200, response.getStatusCode().value());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("completionToken"));
        assertTrue(response.getBody().contains("completionId"));
    }
}
