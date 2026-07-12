package dev.dogeared.admin.security;

import com.sun.net.httpserver.HttpServer;
import dev.dogeared.admin.service.AdminUserService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.client.registration.ClientRegistration;
import org.springframework.security.oauth2.client.userinfo.OAuth2UserRequest;
import org.springframework.security.oauth2.core.AuthorizationGrantType;
import org.springframework.security.oauth2.core.OAuth2AccessToken;
import org.springframework.security.oauth2.core.OAuth2AuthenticationException;
import org.springframework.security.oauth2.core.user.OAuth2User;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.time.Instant;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * Tests the custom Snyk identity resolution. A tiny JDK HttpServer stands in for
 * {@code /rest/self} (JSON:API), so the real WebClient call + parsing is exercised
 * without any extra test dependency.
 */
class SnykOAuth2UserServiceTest {

    private HttpServer server;
    private String body;
    private AdminUserService adminUserService;
    private SnykOAuth2UserService service;

    @BeforeEach
    void setUp() throws IOException {
        adminUserService = mock(AdminUserService.class);
        service = new SnykOAuth2UserService(adminUserService, WebClient.builder().build());

        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/rest/self", exchange -> {
            byte[] out = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/vnd.api+json");
            exchange.sendResponseHeaders(200, out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    private OAuth2UserRequest request() {
        String userInfoUri = "http://127.0.0.1:" + server.getAddress().getPort()
            + "/rest/self?version=2024-10-15";
        ClientRegistration registration = ClientRegistration.withRegistrationId("snyk")
            .clientId("id")
            .clientSecret("secret")
            .authorizationGrantType(AuthorizationGrantType.AUTHORIZATION_CODE)
            .redirectUri("{baseUrl}/login/oauth2/code/snyk")
            .authorizationUri("https://app.snyk.io/oauth2/authorize")
            .tokenUri("https://api.snyk.io/oauth2/token")
            .userInfoUri(userInfoUri)
            .userNameAttributeName("email")
            .build();
        OAuth2AccessToken token = new OAuth2AccessToken(
            OAuth2AccessToken.TokenType.BEARER, "access-token",
            Instant.now(), Instant.now().plusSeconds(300));
        return new OAuth2UserRequest(registration, token);
    }

    @Test
    void adminUser_getsRoleAdminAuthority() {
        body = """
            {"data":{"id":"user-1","attributes":{"email":"micah.silverman@snyk.io","name":"Micah","username":"micah"}}}""";
        when(adminUserService.isAdmin("micah.silverman@snyk.io")).thenReturn(true);

        OAuth2User user = service.loadUser(request());

        assertThat(user.getName()).isEqualTo("micah.silverman@snyk.io");
        assertThat(user.getAuthorities()).extracting("authority").containsExactly("ROLE_ADMIN");
        assertThat(user.<String>getAttribute("name")).isEqualTo("Micah");
        verify(adminUserService).recordLogin("micah.silverman@snyk.io", "user-1", "Micah");
    }

    @Test
    void nonAdmin_isRejected() {
        body = """
            {"data":{"id":"user-2","attributes":{"email":"stranger@snyk.io"}}}""";
        when(adminUserService.isAdmin("stranger@snyk.io")).thenReturn(false);

        assertThatThrownBy(() -> service.loadUser(request()))
            .isInstanceOf(OAuth2AuthenticationException.class)
            .hasMessageContaining("Not an administrator");
    }

    @Test
    void missingEmail_isRejected() {
        body = """
            {"data":{"id":"user-3","attributes":{"name":"No Email"}}}""";

        assertThatThrownBy(() -> service.loadUser(request()))
            .isInstanceOf(OAuth2AuthenticationException.class)
            .hasMessageContaining("no email");
    }
}
