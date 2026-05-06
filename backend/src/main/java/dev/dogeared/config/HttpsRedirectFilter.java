package dev.dogeared.config;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

import java.io.IOException;

// Replaces Spring Security 6's requiresChannel().requiresSecure() — removed in Spring Security 7.
// When a load balancer forwards HTTP, it sets X-Forwarded-Proto=http; we redirect to HTTPS.
// Direct local access (no proxy header) is left alone so dev still works.
@Component
@Profile("!test")
public class HttpsRedirectFilter extends OncePerRequestFilter {

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
        throws ServletException, IOException {

        String proto = request.getHeader("X-Forwarded-Proto");
        if (proto != null && !proto.equalsIgnoreCase("https")) {
            StringBuilder redirect = new StringBuilder("https://")
                .append(request.getServerName())
                .append(request.getRequestURI());
            if (request.getQueryString() != null) {
                redirect.append("?").append(request.getQueryString());
            }
            response.sendRedirect(redirect.toString());
            return;
        }
        chain.doFilter(request, response);
    }
}
