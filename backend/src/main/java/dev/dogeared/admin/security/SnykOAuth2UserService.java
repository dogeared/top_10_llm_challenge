package dev.dogeared.admin.security;

import dev.dogeared.admin.service.AdminUserService;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserService;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.user.DefaultOAuth2User;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Resolves the authenticated Snyk user after the OAuth2 code exchange.
 *
 * <p>Snyk exposes no standard OIDC/userinfo endpoint, so we call {@code GET /rest/self}
 * (the configured {@code user-info-uri}, which carries {@code ?version=...}) with the
 * bearer access token and the JSON:API {@code Accept} header, then read
 * {@code data.attributes.email}.
 *
 * <p><b>Fail closed:</b> the login is rejected (no half-authenticated session) if the
 * profile has no email or the email is not an admin. An admin is granted
 * {@code ROLE_ADMIN} — the Spring/Vaadin authority that maps to our internal
 * {@code admin:rw} role.
 */
@Service
public class SnykOAuth2UserService implements OAuth2UserService<OAuth2UserRequest, OAuth2User> {

    /** Spring Security authority granted to admins; Vaadin {@code @RolesAllowed("ADMIN")} expects this. */
    public static final SimpleGrantedAuthority ROLE_ADMIN = new SimpleGrantedAuthority("ROLE_ADMIN");

    private static final MediaType JSON_API = MediaType.parseMediaType("application/vnd.api+json");
    private static final Logger log = LoggerFactory.getLogger(SnykOAuth2UserService.class);

    private final AdminUserService adminUserService;
    private final WebClient webClient;

    @Autowired
    public SnykOAuth2UserService(AdminUserService adminUserService) {
        this(adminUserService, WebClient.builder().build());
    }

    // Visible for testing: inject a WebClient pointed at a mock server.
    SnykOAuth2UserService(AdminUserService adminUserService, WebClient webClient) {
        this.adminUserService = adminUserService;
        this.webClient = webClient;
    }

    @Override
    public OAuth2User loadUser(OAuth2UserRequest userRequest) throws OAuth2AuthenticationException {
        String userInfoUri = userRequest.getClientRegistration()
            .getProviderDetails().getUserInfoEndpoint().getUri();
        String token = userRequest.getAccessToken().getTokenValue();

        JsonNode body;
        try {
            body = webClient.get()
                .uri(userInfoUri)
                .header(HttpHeaders.AUTHORIZATION, "bearer " + token)
                .accept(JSON_API)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block();
        } catch (RuntimeException e) {
            log.error("Snyk /rest/self request failed", e);
            throw new OAuth2AuthenticationException(new OAuth2Error("userinfo_error"),
                "Failed to load Snyk profile", e);
        }
        if (body == null) {
            throw new OAuth2AuthenticationException(new OAuth2Error("userinfo_error"),
                "Empty Snyk profile response");
        }

        JsonNode data = body.path("data");
        JsonNode attrs = data.path("attributes");
        String id = textOrNull(data, "id");
        String email = textOrNull(attrs, "email");
        String name = textOrNull(attrs, "name");
        String username = textOrNull(attrs, "username");

        // Field names only, not values: dev.dogeared runs at DEBUG in prod too.
        log.debug("Snyk /rest/self -> type={} id={} attributes={}", textOrNull(data, "type"), id,
            attrs.properties().stream().map(Map.Entry::getKey).toList());

        if (email == null || email.isBlank()) {
            // The token has no user identity (e.g. an app/service token, or a scope that
            // withholds the profile). Log what came back -- the generic 403 page won't say.
            log.warn("Snyk profile returned no email; /rest/self body was: {}", body);
            throw new OAuth2AuthenticationException(new OAuth2Error("email_required"),
                "Snyk profile returned no email");
        }
        if (!adminUserService.isAdmin(email)) {
            log.warn("Rejected non-admin Snyk login: '{}' has no {} grant", email, AdminUserService.ADMIN_ROLE);
            throw new OAuth2AuthenticationException(new OAuth2Error("access_denied"),
                "Not an administrator");
        }

        adminUserService.recordLogin(email, id, name);

        Map<String, Object> attributes = new LinkedHashMap<>();
        attributes.put("email", email);
        if (id != null) {
            attributes.put("id", id);
        }
        if (name != null) {
            attributes.put("name", name);
        }
        if (username != null) {
            attributes.put("username", username);
        }
        return new DefaultOAuth2User(List.of(ROLE_ADMIN), attributes, "email");
    }

    private static String textOrNull(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return (v.isMissingNode() || v.isNull()) ? null : v.asText();
    }
}
