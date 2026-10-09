package dev.dogeared.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configuration.EnableWebSecurity;
import org.springframework.security.web.SecurityFilterChain;

// HTTPS enforcement via X-Forwarded-Proto is handled by HttpsRedirectFilter
// (Spring Security 7 removed the requiresChannel DSL).
@Configuration
@EnableWebSecurity
@Profile("!test")
public class WebSecurityConfig {

    // @Order(2): the catch-all. The admin/Vaadin/OAuth chain (AdminSecurityConfig,
    // @Order(1)) has a securityMatcher and takes precedence; everything else falls
    // through here and stays permitAll.
    @Bean
    @Order(2)
    public SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
            // Every state-changing endpoint here lives under /api and authenticates with a token
            // in the request (no cookie/session), so a cross-site form can't ride a victim's
            // credentials. CSRF stays ON for anything else so a future non-API form is covered.
            .csrf(csrf -> csrf.ignoringRequestMatchers("/api/**"))
            .authorizeHttpRequests(authorize -> authorize
                .anyRequest().permitAll()
            );

        return http.build();
    }
}
