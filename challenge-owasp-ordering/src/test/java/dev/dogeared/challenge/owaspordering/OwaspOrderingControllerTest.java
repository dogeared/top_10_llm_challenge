package dev.dogeared.challenge.owaspordering;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.model.IndexSubmissionRequest;
import dev.dogeared.model.Top10Item;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import jakarta.servlet.http.HttpServletRequest;

@SpringBootTest
@ActiveProfiles("test")
@Import(TestEventConfiguration.class)
class OwaspOrderingControllerTest {

    @Autowired
    private OwaspOrderingController controller;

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

        assertEquals(configProperties.getOwasp().getTop10().getItems().size(), response.getBody().getItems().size());

        for (Top10Item configuredItem : configProperties.getOwasp().getTop10().getItems()) {
            assertTrue(response.getBody().getItems().contains(configuredItem.getTitle()));
        }
    }

    @Test
    void submitOrder_WithValidTokenAndCorrectOrder_ShouldReturnOk() {
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();
        List<String> shuffledItems = challengeResponse.getBody().getItems();

        List<String> originalTitles = new ArrayList<>();
        for (Top10Item item : configProperties.getOwasp().getTop10().getItems()) {
            originalTitles.add(item.getTitle());
        }

        List<Integer> correctOrder = new ArrayList<>();
        for (int correctPos = 0; correctPos < originalTitles.size(); correctPos++) {
            String correctItem = originalTitles.get(correctPos);
            int shuffledPos = shuffledItems.indexOf(correctItem);
            correctOrder.add(shuffledPos);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        request.setOrderedList(correctOrder);

        ResponseEntity<String> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("completionToken"));
        assertTrue(response.getBody().contains("completionId"));
    }

    @Test
    void submitOrder_WithInvalidToken_ShouldReturnBadRequest() {
        List<Integer> order = new ArrayList<>();
        for (int i = 0; i < configProperties.getOwasp().getTop10().getItems().size(); i++) {
            order.add(i);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken("invalid.token");
        request.setOrderedList(order);

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<String> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertTrue(response.getBody().contains("Invalid or expired token"));
    }

    @Test
    void submitOrder_WithIncorrectOrder_ShouldReturnBadRequest() {
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        var challengeResponse = controller.getChallenge(mockRequest);
        String token = challengeResponse.getBody().getToken();

        List<Integer> wrongOrder = new ArrayList<>();
        for (int i = configProperties.getOwasp().getTop10().getItems().size() - 1; i >= 0; i--) {
            wrongOrder.add(i);
        }

        IndexSubmissionRequest request = new IndexSubmissionRequest();
        request.setToken(token);
        request.setOrderedList(wrongOrder);

        ResponseEntity<String> response = controller.submitOrder(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertTrue(response.getBody().contains("Incorrect order"));
    }
}
