package dev.dogeared.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;

import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Exercises doFilterInternal directly (protected method, same package) since
 * the filter is @Profile("!test") and would not be wired into the "test"
 * profile's application context.
 */
class HttpsRedirectFilterTest {

    private final HttpsRedirectFilter filter = new HttpsRedirectFilter();

    @Test
    void headerMissing_passesThroughWithoutRedirect() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader("X-Forwarded-Proto")).thenReturn(null);

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendRedirect(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void headerIsHttps_caseInsensitive_passesThroughWithoutRedirect() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader("X-Forwarded-Proto")).thenReturn("HtTpS");

        filter.doFilterInternal(request, response, chain);

        verify(chain).doFilter(request, response);
        verify(response, never()).sendRedirect(org.mockito.ArgumentMatchers.anyString());
    }

    @Test
    void headerIsHttp_withQueryString_redirectsToHttpsWithQuery() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader("X-Forwarded-Proto")).thenReturn("http");
        when(request.getServerName()).thenReturn("example.com");
        when(request.getRequestURI()).thenReturn("/api/foo");
        when(request.getQueryString()).thenReturn("bar=baz");

        filter.doFilterInternal(request, response, chain);

        verify(response).sendRedirect("https://example.com/api/foo?bar=baz");
        verify(chain, never()).doFilter(eq(request), eq(response));
    }

    @Test
    void headerIsHttp_withoutQueryString_redirectsToHttpsWithoutQuestionMark() throws Exception {
        HttpServletRequest request = mock(HttpServletRequest.class);
        HttpServletResponse response = mock(HttpServletResponse.class);
        FilterChain chain = mock(FilterChain.class);

        when(request.getHeader("X-Forwarded-Proto")).thenReturn("http");
        when(request.getServerName()).thenReturn("example.com");
        when(request.getRequestURI()).thenReturn("/api/foo");
        when(request.getQueryString()).thenReturn(null);

        filter.doFilterInternal(request, response, chain);

        verify(response).sendRedirect("https://example.com/api/foo");
        verify(chain, never()).doFilter(eq(request), eq(response));
    }
}
