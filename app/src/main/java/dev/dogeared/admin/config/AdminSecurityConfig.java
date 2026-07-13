package dev.dogeared.admin.config;

import com.vaadin.flow.spring.security.VaadinSecurityConfigurer;
import dev.dogeared.admin.security.SnykOAuth2UserService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.annotation.Order;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContext;
import org.springframework.security.oauth2.client.registration.ClientRegistrationRepository;
import org.springframework.security.oauth2.client.web.DefaultOAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestCustomizers;
import org.springframework.security.oauth2.client.web.OAuth2AuthorizationRequestResolver;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;
import org.springframework.security.web.context.SecurityContextRepository;

import java.util.function.Consumer;

/**
 * Security for the hidden {@code /admin} Vaadin console. This chain (@Order(1))
 * has a {@code securityMatcher} scoped to the admin/Vaadin/OAuth paths and takes
 * precedence over the catch-all permitAll chain in
 * {@code dev.dogeared.config.WebSecurityConfig} (@Order(2)).
 *
 * <p>Vaadin is mapped to {@code /admin/*} (see {@code vaadin.url-mapping}), so
 * hitting {@code /admin} unauthenticated is denied by Vaadin's navigation access
 * control and, since {@code oauth2LoginPage} points straight at the single Snyk
 * registration, the browser is sent immediately into the Snyk OAuth flow.
 * View access is gated by {@code @RolesAllowed("ADMIN")} on the views.
 */
@Configuration
@Profile("!test")
public class AdminSecurityConfig {

    private static final Logger log = LoggerFactory.getLogger(AdminSecurityConfig.class);

    private static final String SNYK_LOGIN = "/oauth2/authorization/snyk";
    private static final String ADMIN_HOME = "/admin";

    /** Raised by OAuth2LoginAuthenticationFilter when the saved authorization request is gone. */
    private static final String AUTHORIZATION_REQUEST_NOT_FOUND = "authorization_request_not_found";

    private static final SecurityContextRepository SESSION_CONTEXT_REPOSITORY =
        new HttpSessionSecurityContextRepository();

    // Vaadin's client engine needs a relaxed CSP (inline/eval + data/blob assets).
    private static final String VAADIN_CSP = String.join(" ",
        "default-src 'self';",
        "script-src 'self' 'unsafe-inline' 'unsafe-eval';",
        "style-src 'self' 'unsafe-inline';",
        "img-src 'self' data: blob:;",
        "font-src 'self' data:;",
        "connect-src 'self';",
        "object-src 'none';",
        "base-uri 'self';",
        "frame-ancestors 'none';");

    @Bean
    @Order(1)
    SecurityFilterChain adminSecurityFilterChain(HttpSecurity http,
                                                 SnykOAuth2UserService snykUserService,
                                                 OAuth2AuthorizationRequestResolver snykAuthorizationRequestResolver,
                                                 AuthenticationFailureHandler adminAuthenticationFailureHandler)
            throws Exception {

        http.securityMatcher(
            "/admin", "/admin/**",
            "/VAADIN/**",
            "/oauth2/authorization/**",
            "/login/oauth2/code/**");

        // Configure the (singleton) OAuth2LoginConfigurer that VaadinSecurityConfigurer
        // also applies: force PKCE + prompt=login via our resolver, resolve identity
        // via /rest/self, and fail closed for non-admins.
        http.oauth2Login(oauth -> oauth
            .authorizationEndpoint(a -> a.authorizationRequestResolver(snykAuthorizationRequestResolver))
            .userInfoEndpoint(u -> u.userService(snykUserService))
            .failureHandler(adminAuthenticationFailureHandler));

        http.headers(headers -> headers
            .contentSecurityPolicy(csp -> csp.policyDirectives(VAADIN_CSP)));

        // VaadinSecurityConfigurer wires CSRF, request cache, navigation access
        // control, permits Vaadin framework endpoints, and points the login page
        // at the single Snyk registration (straight into the OAuth flow).
        http.with(VaadinSecurityConfigurer.vaadin(), configurer ->
            configurer.oauth2LoginPage(SNYK_LOGIN));

        return http.build();
    }

    /**
     * Authorization-request resolver forcing PKCE (S256) on this confidential
     * client and adding Snyk's {@code prompt=login} so the Snyk login screen is
     * always shown (Spring only auto-enables PKCE for public clients).
     */
    @Bean
    OAuth2AuthorizationRequestResolver snykAuthorizationRequestResolver(ClientRegistrationRepository repo) {
        DefaultOAuth2AuthorizationRequestResolver resolver =
            new DefaultOAuth2AuthorizationRequestResolver(repo, "/oauth2/authorization");
        Consumer<org.springframework.security.oauth2.core.endpoint.OAuth2AuthorizationRequest.Builder> pkce =
            OAuth2AuthorizationRequestCustomizers.withPkce();
        resolver.setAuthorizationRequestCustomizer(builder -> {
            pkce.accept(builder);
            builder.additionalParameters(params -> params.put("prompt", "login"));
        });
        return resolver;
    }

    /**
     * Non-admins (and profiles with no email) are rejected with a terminal 403 —
     * redirecting back to {@code /admin} would just loop through OAuth again.
     *
     * <p>The browser deliberately gets one generic message for every failure mode, but
     * the real cause is logged: this handler also fires for token-exchange failures and
     * a failed {@code /rest/self} call, neither of which means "not an admin".
     *
     * <p>One failure is <em>not</em> a failure: a duplicate callback. The saved
     * authorization request is single-use, so if the callback is replayed (browser
     * prefetch, an https tunnel retrying, a double-submit) the replay finds nothing and
     * raises {@code authorization_request_not_found} — even though the first callback
     * already authenticated the session. 403'ing a logged-in admin there is just wrong,
     * so send them on to the console instead.
     */
    @Bean
    AuthenticationFailureHandler adminAuthenticationFailureHandler() {
        return (request, response, exception) -> {
            String code = (exception instanceof OAuth2AuthenticationException oae)
                ? oae.getError().getErrorCode()
                : "authentication_failure";

            if (AUTHORIZATION_REQUEST_NOT_FOUND.equals(code) && isAlreadyAuthenticated(request)) {
                log.debug("Stale OAuth callback on an already-authenticated session; "
                    + "redirecting to the console instead of failing");
                response.sendRedirect(request.getContextPath() + ADMIN_HOME);
                return;
            }

            log.warn("Admin login rejected [{}]: {}", code, exception.getMessage(), exception);

            response.setStatus(403);
            response.setContentType("text/html;charset=UTF-8");
            response.getWriter().write("""
                <!doctype html><html><head><title>Access denied</title></head>
                <body style="font-family:system-ui;margin:3rem">
                <h1>Access denied</h1>
                <p>Your Snyk account is not authorized for the admin console.</p>
                </body></html>""");
        };
    }

    /**
     * True if the session already holds a real (non-anonymous) login. Read from the session
     * repository, not {@code SecurityContextHolder}: the context holder is cleared before the
     * failure handler runs.
     */
    private static boolean isAlreadyAuthenticated(HttpServletRequest request) {
        SecurityContext context = SESSION_CONTEXT_REPOSITORY.loadDeferredContext(request).get();
        Authentication auth = context.getAuthentication();
        return auth != null
            && auth.isAuthenticated()
            && !(auth instanceof AnonymousAuthenticationToken);
    }
}
