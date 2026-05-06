package dev.dogeared.controller;

import dev.dogeared.config.TestEventConfiguration;
import dev.dogeared.exception.VerificationException;
import dev.dogeared.model.CompleteSubmissionRequest;
import org.junit.jupiter.api.Disabled;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.test.context.ActiveProfiles;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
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

    @Test
    void complete_WithNullUrl_ShouldReturnBadRequest() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl(null);

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");

        VerificationException exception = assertThrows(
            VerificationException.class,
            () -> controller.proof(mockRequest, request)
        );

        assertTrue(exception.getMessage().contains("URL is required"));
    }

    @Test
    void complete_WithEmptyUrl_ShouldReturnBadRequest() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");

        VerificationException exception = assertThrows(
            VerificationException.class,
            () -> controller.proof(mockRequest, request)
        );

        assertTrue(exception.getMessage().contains("URL is required"));
    }

    @Test
    void complete_WithWhitespaceUrl_ShouldReturnBadRequest() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("   ");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");

        VerificationException exception = assertThrows(
            VerificationException.class,
            () -> controller.proof(mockRequest, request)
        );

        assertTrue(exception.getMessage().contains("URL is required"));
    }

    @Test
    void complete_WithNonGitHubUrl_ShouldReturnSCMProviderError() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://example.com/not-github");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");

        VerificationException exception = assertThrows(
            VerificationException.class,
            () -> controller.proof(mockRequest, request)
        );

        assertTrue(exception.getMessage().contains("Unsupported SCM provider"));
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithNonExistentGitHubUser_ShouldReturnAccountValidationError() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://github.com/this-user-should-not-exist-12345-xyz");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<String> response = controller.proof(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().contains("SCM account is not old enough"));
    }

    @Test
    @Disabled("Disabled due to GitHub API rate limiting - test makes actual GitHub API calls")
    void complete_WithNonJsonGitHubUrl_ShouldReturnJsonError() {
        CompleteSubmissionRequest request = new CompleteSubmissionRequest();
        request.setVerifyUrl("https://raw.githubusercontent.com/octocat/Hello-World/master/README");

        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        ResponseEntity<String> response = controller.proof(mockRequest, request);

        assertEquals(HttpStatus.BAD_REQUEST, response.getStatusCode());
        assertNotNull(response.getBody());
        String body = response.getBody();

        assertTrue(
            body.startsWith("Failed to parse content as JSON:") ||
            body.contains("SCM account is not old enough"),
            "Expected JSON parsing error or account validation error, but got: " + body
        );
    }
}
