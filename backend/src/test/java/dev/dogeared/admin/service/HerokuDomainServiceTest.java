package dev.dogeared.admin.service;

import com.sun.net.httpserver.HttpServer;
import dev.dogeared.admin.service.HerokuDomainService.HerokuDomainException;
import dev.dogeared.config.HerokuProperties;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.reactive.function.client.WebClient;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * A tiny JDK HttpServer stands in for the Heroku Platform API, so the real WebClient call and
 * parsing are exercised without an extra test dependency (same approach as SnykOAuth2UserServiceTest).
 */
class HerokuDomainServiceTest {

    private HttpServer server;
    private HerokuProperties props;
    private HerokuDomainService service;

    // Canned response per HTTP method, so a POST and its follow-up GET can answer differently.
    private final Map<String, Integer> status = new HashMap<>();
    private final Map<String, String> body = new HashMap<>();
    private final List<String> requests = new ArrayList<>();
    private final Map<String, String> requestBodies = new HashMap<>();   // captured by method

    private void stub(String method, int code, String json) {
        status.put(method, code);
        body.put(method, json);
    }

    @BeforeEach
    void setUp() throws IOException {
        server = HttpServer.create(new InetSocketAddress(0), 0);
        server.createContext("/", exchange -> {
            String method = exchange.getRequestMethod();
            requests.add(method + " " + exchange.getRequestURI().getPath());
            requestBodies.put(method,
                new String(exchange.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] out = body.getOrDefault(method, "{}").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.getOrDefault(method, 200), out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();

        props = new HerokuProperties();
        props.setApiKey("token");
        props.setAppName("llmtop10");
        props.setApiBaseUrl("http://localhost:" + server.getAddress().getPort());
        service = new HerokuDomainService(props, WebClient.builder().build());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void provisionReturnsTheCnameHerokuHandsBack() {
        stub("POST", 201, """
            {"hostname":"acme.snykchallenge.io","cname":"abc-123.herokudns.com","status":"pending",
             "acm_status":null,"acm_status_reason":null}""");

        HerokuDomainService.Domain domain = service.provision("acme.snykchallenge.io");

        assertThat(domain.hostname()).isEqualTo("acme.snykchallenge.io");
        assertThat(domain.cname()).isEqualTo("abc-123.herokudns.com");
        assertThat(domain.status()).isEqualTo("pending");
        assertThat(domain.isCertificateIssued()).isFalse();
        assertThat(domain.describeAcm()).isEqualTo("pending (no ACM status yet)");
        // sni_endpoint MUST be present and null. Omitting it makes Heroku reject the create with
        // 422 "Require params: sni_endpoint." once the app has any SNI endpoints (ACM certs).
        assertThat(requestBodies.get("POST"))
            .contains("\"sni_endpoint\":null")
            .contains("\"hostname\":\"acme.snykchallenge.io\"");
        assertThat(requests).containsExactly("POST /apps/llmtop10/domains");
    }

    @Test
    void findReturnsTheDomainWhenAttached() {
        stub("GET", 200, """
            {"hostname":"acme.snykchallenge.io","cname":"abc-123.herokudns.com","status":"succeeded"}""");

        assertThat(service.find("acme.snykchallenge.io")).get()
            .extracting(HerokuDomainService.Domain::cname)
            .isEqualTo("abc-123.herokudns.com");
        assertThat(requests).containsExactly("GET /apps/llmtop10/domains/acme.snykchallenge.io");
    }

    @Test
    void findIsEmptyWhenTheDomainIsNotAttached() {
        stub("GET", 404, """
            {"id":"not_found","message":"Couldn't find that domain."}""");

        assertThat(service.find("nope.snykchallenge.io")).isEmpty();
    }

    /** Re-pressing Provision must not be an error: Heroku 422s a duplicate, so read it back. */
    @Test
    void provisionIsIdempotent_anAlreadyAttachedDomainIsReturnedNotThrown() {
        stub("POST", 422, """
            {"id":"invalid_params","message":"Name is already taken"}""");
        stub("GET", 200, """
            {"hostname":"acme.snykchallenge.io","cname":"abc-123.herokudns.com","status":"succeeded"}""");

        HerokuDomainService.Domain domain = service.provision("acme.snykchallenge.io");

        assertThat(domain.cname()).isEqualTo("abc-123.herokudns.com");
        assertThat(requests).containsExactly(
            "POST /apps/llmtop10/domains",
            "GET /apps/llmtop10/domains/acme.snykchallenge.io");
    }

    /** Heroku's reason lives in the body; a bare status code would be useless in the console. */
    @Test
    void surfacesHerokuErrorDetailOnFailure() {
        stub("POST", 403, """
            {"id":"forbidden","message":"You do not have access to the app llmtop10."}""");

        assertThatThrownBy(() -> service.provision("acme.snykchallenge.io"))
            .isInstanceOf(HerokuDomainException.class)
            .hasMessageContaining("403")
            .hasMessageContaining("You do not have access");
    }

    @Test
    void isNotConfiguredWithoutTokenOrAppName() {
        HerokuProperties bare = new HerokuProperties();
        HerokuDomainService unconfigured = new HerokuDomainService(bare, WebClient.builder().build());

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.provision("acme.snykchallenge.io"))
            .isInstanceOf(HerokuDomainException.class)
            .hasMessageContaining("HEROKU_API_KEY");
    }

    @Test
    void mintsTheEventHostnameFromTheEventName() {
        assertThat(service.hostnameFor("acme")).isEqualTo("acme.snykchallenge.io");
    }

    /** Event names are free text in Redis; hostname labels are not. */
    @Test
    void slugifiesEventNamesThatArentValidHostnameLabels() {
        assertThat(service.hostnameFor("AI Security Engineer!")).isEqualTo("ai-security-engineer.snykchallenge.io");
        assertThat(service.hostnameFor("  spaced  out  ")).isEqualTo("spaced-out.snykchallenge.io");
        assertThat(service.hostnameFor("")).isEmpty();
        assertThat(service.hostnameFor(null)).isEmpty();
    }

    /** The Check button reports ACM state; "cert issued" is the only terminal success. */
    @Test
    void readsAcmStateBack() {
        stub("GET", 200, """
            {"hostname":"acme.snykchallenge.io","cname":"abc-123.herokudns.com","status":"succeeded",
             "acm_status":"cert issued","acm_status_reason":null}""");

        HerokuDomainService.Domain domain = service.find("acme.snykchallenge.io").orElseThrow();

        assertThat(domain.isCertificateIssued()).isTrue();
        assertThat(domain.describeAcm()).isEqualTo("cert issued");
    }

    /** A failing ACM carries Heroku's reason -- "failing" alone tells an admin nothing. */
    @Test
    void acmFailureCarriesHerokuReason() {
        stub("GET", 200, """
            {"hostname":"acme.snykchallenge.io","cname":"abc-123.herokudns.com","status":"succeeded",
             "acm_status":"failing","acm_status_reason":"DNS record not found"}""");

        HerokuDomainService.Domain domain = service.find("acme.snykchallenge.io").orElseThrow();

        assertThat(domain.isCertificateIssued()).isFalse();
        assertThat(domain.describeAcm()).isEqualTo("failing — DNS record not found");
    }
}
