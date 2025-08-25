package dev.dogeared.config;

import dev.dogeared.service.RateLimitingService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.io.PrintWriter;
import java.io.StringWriter;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
class RateLimitInterceptorTest {

    @Mock
    private RateLimitingService rateLimitingService;

    @Mock
    private HttpServletRequest request;

    @Mock
    private HttpServletResponse response;

    @Mock
    private Object handler;

    private RateLimitInterceptor rateLimitInterceptor;
    private StringWriter responseWriter;

    @BeforeEach
    void setUp() throws Exception {
        rateLimitInterceptor = new RateLimitInterceptor(rateLimitingService);
        responseWriter = new StringWriter();
    }

    @Test
    void shouldAllowRequestWhenWithinRateLimit() throws Exception {
        // Arrange
        when(request.getRemoteAddr()).thenReturn("192.168.1.1");
        when(request.getRequestURI()).thenReturn("/api/challenge");
        when(rateLimitingService.isAllowed("192.168.1.1:/api/challenge")).thenReturn(true);

        // Act
        boolean result = rateLimitInterceptor.preHandle(request, response, handler);

        // Assert
        assertTrue(result);
        verify(rateLimitingService).isAllowed("192.168.1.1:/api/challenge");
        verify(response, never()).setStatus(anyInt());
    }

    @Test
    void shouldRejectRequestWhenRateLimitExceeded() throws Exception {
        // Arrange
        when(request.getRemoteAddr()).thenReturn("192.168.1.1");
        when(request.getRequestURI()).thenReturn("/api/challenge");
        when(rateLimitingService.isAllowed("192.168.1.1:/api/challenge")).thenReturn(false);
        when(response.getWriter()).thenReturn(new PrintWriter(responseWriter));

        // Act
        boolean result = rateLimitInterceptor.preHandle(request, response, handler);

        // Assert
        assertFalse(result);
        verify(rateLimitingService).isAllowed("192.168.1.1:/api/challenge");
        verify(response).setStatus(429);
        verify(response).setContentType("application/json");
        
        String responseBody = responseWriter.toString();
        assertTrue(responseBody.contains("Rate limit exceeded"));
    }

    @Test
    void shouldUseXForwardedForHeaderWhenPresent() throws Exception {
        // Arrange
        when(request.getHeader("X-Forwarded-For")).thenReturn("203.0.113.1, 192.168.1.1");
        when(request.getRequestURI()).thenReturn("/api/challenge");
        when(rateLimitingService.isAllowed("203.0.113.1:/api/challenge")).thenReturn(true);

        // Act
        rateLimitInterceptor.preHandle(request, response, handler);

        // Assert
        verify(rateLimitingService).isAllowed("203.0.113.1:/api/challenge");
    }

    @Test
    void shouldUseXRealIpHeaderWhenXForwardedForNotPresent() throws Exception {
        // Arrange
        when(request.getHeader("X-Forwarded-For")).thenReturn(null);
        when(request.getHeader("X-Real-IP")).thenReturn("203.0.113.1");
        when(request.getRequestURI()).thenReturn("/api/challenge");
        when(rateLimitingService.isAllowed("203.0.113.1:/api/challenge")).thenReturn(true);

        // Act
        rateLimitInterceptor.preHandle(request, response, handler);

        // Assert
        verify(rateLimitingService).isAllowed("203.0.113.1:/api/challenge");
    }

    @Test
    void shouldFallbackToRemoteAddrWhenNoProxyHeaders() throws Exception {
        // Arrange
        when(request.getHeader("X-Forwarded-For")).thenReturn(null);
        when(request.getHeader("X-Real-IP")).thenReturn(null);
        when(request.getRemoteAddr()).thenReturn("192.168.1.1");
        when(request.getRequestURI()).thenReturn("/api/challenge");
        when(rateLimitingService.isAllowed("192.168.1.1:/api/challenge")).thenReturn(true);

        // Act
        rateLimitInterceptor.preHandle(request, response, handler);

        // Assert
        verify(rateLimitingService).isAllowed("192.168.1.1:/api/challenge");
    }

    @Test
    void shouldCreateDifferentKeysForDifferentEndpoints() throws Exception {
        // Arrange
        when(request.getRemoteAddr()).thenReturn("192.168.1.1");
        when(request.getRequestURI()).thenReturn("/api/different");
        when(rateLimitingService.isAllowed("192.168.1.1:/api/different")).thenReturn(true);

        // Act
        rateLimitInterceptor.preHandle(request, response, handler);

        // Assert
        verify(rateLimitingService).isAllowed("192.168.1.1:/api/different");
    }
}