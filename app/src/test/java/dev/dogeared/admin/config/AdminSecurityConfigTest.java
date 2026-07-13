package dev.dogeared.admin.config;

import dev.dogeared.admin.security.SnykOAuth2UserService;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextImpl;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.web.authentication.AuthenticationFailureHandler;
import org.springframework.security.web.context.HttpSessionSecurityContextRepository;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * The admin OAuth failure handler. The interesting case is the replayed callback: the saved
 * authorization request is single-use, so a duplicate callback (browser prefetch, an https
 * tunnel retrying) fails with authorization_request_not_found <em>after</em> the real one has
 * already logged the admin in. That must not 403 a live session.
 */
class AdminSecurityConfigTest {

    private static final String STALE_CALLBACK = "authorization_request_not_found";

    private final AuthenticationFailureHandler handler =
        new AdminSecurityConfig().adminAuthenticationFailureHandler();

    @Test
    void staleCallbackOnAuthenticatedSessionRedirectsToConsole() throws Exception {
        MockHttpServletRequest request = requestWithAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                "micah.silverman@snyk.io", null, List.of(SnykOAuth2UserService.ROLE_ADMIN)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(request, response, oauthFailure(STALE_CALLBACK));

        assertThat(response.getStatus()).isEqualTo(302);
        assertThat(response.getRedirectedUrl()).isEqualTo("/admin");
    }

    @Test
    void staleCallbackWithNoSessionIsDenied() throws Exception {
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(
            new MockHttpServletRequest(), response, oauthFailure(STALE_CALLBACK));

        assertThat(response.getStatus()).isEqualTo(403);
    }

    @Test
    void staleCallbackWithOnlyAnonymousSessionIsDenied() throws Exception {
        MockHttpServletRequest request = requestWithAuthentication(new AnonymousAuthenticationToken(
            "key", "anonymous", AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(request, response, oauthFailure(STALE_CALLBACK));

        assertThat(response.getStatus()).isEqualTo(403);
    }

    /** A live session must not launder a genuine rejection into a redirect. */
    @Test
    void nonAdminIsDeniedEvenWithAnAuthenticatedSession() throws Exception {
        MockHttpServletRequest request = requestWithAuthentication(
            UsernamePasswordAuthenticationToken.authenticated(
                "micah.silverman@snyk.io", null, List.of(SnykOAuth2UserService.ROLE_ADMIN)));
        MockHttpServletResponse response = new MockHttpServletResponse();

        handler.onAuthenticationFailure(request, response, oauthFailure("access_denied"));

        assertThat(response.getStatus()).isEqualTo(403);
        assertThat(response.getContentAsString()).contains("Access denied");
    }

    private static MockHttpServletRequest requestWithAuthentication(Authentication authentication) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.getSession().setAttribute(
            HttpSessionSecurityContextRepository.SPRING_SECURITY_CONTEXT_KEY,
            new SecurityContextImpl(authentication));
        return request;
    }

    private static OAuth2AuthenticationException oauthFailure(String errorCode) {
        return new OAuth2AuthenticationException(new OAuth2Error(errorCode));
    }
}
