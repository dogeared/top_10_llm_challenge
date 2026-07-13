package dev.dogeared.config;

import jakarta.servlet.http.HttpServletResponse;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;
import org.springframework.web.servlet.HandlerInterceptor;

import jakarta.servlet.http.HttpServletRequest;

/**
 * Security headers configuration to address OWASP ZAP security warnings.
 *
 * This configuration adds the following security headers:
 * - X-Content-Type-Options: nosniff (prevents MIME type sniffing)
 * - Strict-Transport-Security: enforces HTTPS connections
 * - Cache-Control: prevents caching of sensitive data
 * - Cross-Origin-Embedder-Policy: allows embedding from trusted external origins
 * - Cross-Origin-Opener-Policy: isolates browsing context
 * - Content-Security-Policy: restricts resource loading to trusted origins
 *
 * Allowed external origins:
 * - https://api.qrserver.com (QR code generation)
 * - https://robohash.snykchallenge.io (Avatar images)
 */
@Configuration
public class SecurityHeadersConfig implements WebMvcConfigurer {

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // The Vaadin admin console (/admin/*, plus /VAADIN static) is served by the
        // Vaadin servlet, not the DispatcherServlet, and needs a relaxed CSP set on
        // its own security chain (AdminSecurityConfig). Exclude those paths so this
        // strict, MVC-scoped policy never competes with the Vaadin one.
        registry.addInterceptor(securityHeadersInterceptor())
            .excludePathPatterns("/admin", "/admin/**", "/VAADIN/**");
    }

    @Bean
    public HandlerInterceptor securityHeadersInterceptor() {
        return new HandlerInterceptor() {
            @Override
            public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
                // Prevent MIME type sniffing
                // Addresses: WARN-NEW: X-Content-Type-Options Header Missing [10021]
                response.setHeader("X-Content-Type-Options", "nosniff");

                // Enforce HTTPS and enable HSTS
                // Addresses: WARN-NEW: Strict-Transport-Security Header Not Set [10035]
                // max-age=31536000 (1 year), includeSubDomains applies to all subdomains
                response.setHeader("Strict-Transport-Security", "max-age=31536000; includeSubDomains");

                // Protection against Spectre-type attacks with allowed cross-origin resources
                // Addresses: WARN-NEW: Insufficient Site Isolation Against Spectre Vulnerability [90004]
                // Using 'credentialless' instead of 'require-corp' to allow external resources
                // without requiring CORP headers from third-party origins
                response.setHeader("Cross-Origin-Embedder-Policy", "credentialless");
                response.setHeader("Cross-Origin-Opener-Policy", "same-origin");

                // Content Security Policy - restrict resource loading to trusted origins
                // Allow images from self, QR code service, and avatar service
                String cspPolicy = "default-src 'self'; " +
                    "img-src 'self' https://api.qrserver.com https://robohash.snykchallenge.io data:; " +
                    "script-src 'self' 'unsafe-inline'; " +
                    "style-src 'self' 'unsafe-inline'; " +
                    "connect-src 'self'; " +
                    "font-src 'self'; " +
                    "object-src 'none'; " +
                    "base-uri 'self'; " +
                    "form-action 'self'; " +
                    "frame-ancestors 'none';";
                response.setHeader("Content-Security-Policy", cspPolicy);

                // Prevent caching of sensitive data
                // Addresses: WARN-NEW: Re-examine Cache-control Directives [10015]
                // Addresses: WARN-NEW: Storable and Cacheable Content [10049]
                String path = request.getRequestURI();
                if (path.startsWith("/api/")) {
                    // API endpoints should not be cached
                    response.setHeader("Cache-Control", "no-store, no-cache, must-revalidate, private");
                    response.setHeader("Pragma", "no-cache");
                    response.setHeader("Expires", "0");
                } else {
                    // Static content can have some caching but with validation
                    response.setHeader("Cache-Control", "no-cache, must-revalidate");
                }

                return true;
            }
        };
    }
}
