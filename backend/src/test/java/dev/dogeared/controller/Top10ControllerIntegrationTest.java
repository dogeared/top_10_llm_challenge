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

import java.nio.charset.StandardCharsets;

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
            body.contains("Could not parse content as JSON") ||
            body.contains("SCM account is not old enough"),
            "Expected JSON parsing error or account validation error, but got: " + body
        );
    }

    // Regression guard for the leaderboard "mojibake" bug. The header carries
    // non-ASCII glyphs (● U+25CF, — U+2014); the page must both declare UTF-8
    // in-document and be served as text/html;charset=UTF-8 so they render
    // correctly instead of as garbled bytes.
    @Test
    void getLeaderboard_servesUtf8_andRendersHeaderGlyphsWithoutMojibake() {
        HttpServletRequest mockRequest = mock(HttpServletRequest.class);
        when(mockRequest.getServerName()).thenReturn("test-event.example.com");
        when(mockRequest.getRequestURL())
            .thenReturn(new StringBuffer("https://test-event.example.com/leaderboard"));
        when(mockRequest.getRequestURI()).thenReturn("/leaderboard");

        ResponseEntity<String> response = controller.getLeaderboard(mockRequest);

        assertEquals(HttpStatus.OK, response.getStatusCode());
        assertNotNull(response.getHeaders().getContentType());
        assertEquals(
            StandardCharsets.UTF_8,
            response.getHeaders().getContentType().getCharset(),
            "leaderboard must be served as text/html;charset=UTF-8"
        );

        String body = response.getBody();
        assertNotNull(body);
        assertTrue(
            body.toLowerCase().contains("<meta charset=\"utf-8\">"),
            "leaderboard page must declare <meta charset=\"UTF-8\">"
        );
        // The exact glyphs that regressed must round-trip intact (no mojibake).
        assertTrue(body.contains("● LIVE"), "live indicator glyph missing or garbled");
        assertTrue(body.contains("top — leaderboard.sh"), "em-dash titlebar missing or garbled");
    }
}
