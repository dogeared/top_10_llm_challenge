package dev.dogeared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Spring Security configuration for HTTPS enforcement and authentication.
 *
 * This configuration:
 * 1. Allows all endpoints to be accessed without authentication
 * 2. Enforces HTTPS by checking for X-Forwarded-Proto header (for load balancer/proxy scenarios)
 * 3. Disables CSRF protection (using custom token-based authentication instead)
 */
@Configuration
@EnableWebSecurity
@Profile("!test")
public class WebSecurityConfig {

    @Bean
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            // Disable CSRF protection
            // The application uses custom token-based authentication (JWT) instead of session-based auth
            // CSRF protection is not needed for stateless APIs using tokens
            .csrf(csrf -> csrf.disable())

            // Require HTTPS for all requests
            // This checks for X-Forwarded-Proto header set by load balancers/proxies
            // If the header indicates HTTP, Spring Security will redirect to HTTPS
            .requiresChannel(channel -> channel
                .requestMatchers(request -> {
                    String proto = request.getHeader("X-Forwarded-Proto");
                    // If X-Forwarded-Proto header is present and not "https", require secure channel
                    return proto != null && !proto.equals("https");
                })
                .requiresSecure()
            )

            // Authorization configuration - permit all endpoints without authentication
            .authorizeHttpRequests(authorize -> authorize
                .anyRequest().permitAll()
            );

        return http.build();
    }
}
