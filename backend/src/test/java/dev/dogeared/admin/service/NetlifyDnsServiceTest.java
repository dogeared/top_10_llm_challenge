package dev.dogeared.admin.service;

import com.sun.net.httpserver.HttpServer;
import dev.dogeared.admin.service.NetlifyDnsService.NetlifyDnsException;
import dev.dogeared.config.NetlifyProperties;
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

/** A stub Netlify API (JDK HttpServer), so the real WebClient call and parsing are exercised. */
class NetlifyDnsServiceTest {

    private static final String HOST = "acme.snykchallenge.io";
    private static final String TARGET = "abc-123.herokudns.com";

    private HttpServer server;
    private NetlifyDnsService service;

    private final Map<String, Integer> status = new HashMap<>();
    private final Map<String, String> body = new HashMap<>();
    private final List<String> requests = new ArrayList<>();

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
            byte[] out = body.getOrDefault(method, "[]").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(status.getOrDefault(method, 200), out.length);
            try (OutputStream os = exchange.getResponseBody()) {
                os.write(out);
            }
        });
        server.start();

        NetlifyProperties props = new NetlifyProperties();
        props.setApiKey("token");
        props.setZoneId("zone-1");
        props.setApiBaseUrl("http://localhost:" + server.getAddress().getPort());
        service = new NetlifyDnsService(props, WebClient.builder().build());
    }

    @AfterEach
    void tearDown() {
        server.stop(0);
    }

    @Test
    void provisionCreatesTheCnameRecord() {
        stub("GET", 200, "[]");   // zone has no record for this hostname yet
        stub("POST", 201, """
            {"id":"rec-1","hostname":"acme.snykchallenge.io","type":"CNAME","value":"abc-123.herokudns.com"}""");

        NetlifyDnsService.DnsRecord record = service.provision(HOST, TARGET);

        assertThat(record.id()).isEqualTo("rec-1");
        assertThat(record.hostname()).isEqualTo(HOST);
        assertThat(record.value()).isEqualTo(TARGET);
        assertThat(requests).containsExactly(
            "GET /dns_zones/zone-1/dns_records",
            "POST /dns_zones/zone-1/dns_records");
    }

    @Test
    void findPicksTheCnameForTheHostnameOutOfTheZone() {
        stub("GET", 200, """
            [{"id":"other","hostname":"www.snykchallenge.io","type":"CNAME","value":"nope.example.com"},
             {"id":"a-rec","hostname":"acme.snykchallenge.io","type":"A","value":"1.2.3.4"},
             {"id":"rec-1","hostname":"acme.snykchallenge.io","type":"CNAME","value":"abc-123.herokudns.com"}]""");

        assertThat(service.find(HOST)).get()
            .extracting(NetlifyDnsService.DnsRecord::id)
            .isEqualTo("rec-1");
    }

    @Test
    void findIsEmptyWhenTheZoneHasNoSuchRecord() {
        stub("GET", 200, """
            [{"id":"other","hostname":"www.snykchallenge.io","type":"CNAME","value":"nope.example.com"}]""");

        assertThat(service.find(HOST)).isEmpty();
    }

    /** Re-pressing Provision must not duplicate the record. */
    @Test
    void provisionIsIdempotent_anExistingMatchingRecordIsReturned() {
        stub("GET", 200, """
            [{"id":"rec-1","hostname":"acme.snykchallenge.io","type":"CNAME","value":"abc-123.herokudns.com"}]""");

        NetlifyDnsService.DnsRecord record = service.provision(HOST, TARGET);

        assertThat(record.id()).isEqualTo("rec-1");
        assertThat(requests).containsExactly("GET /dns_zones/zone-1/dns_records");   // no POST
    }

    /**
     * A record pointing somewhere else is a conflict, not something to silently repoint — quietly
     * rewriting live DNS is not what a button press should do.
     */
    @Test
    void provisionRefusesToRepointARecordThatTargetsSomethingElse() {
        stub("GET", 200, """
            [{"id":"rec-1","hostname":"acme.snykchallenge.io","type":"CNAME","value":"someone-else.herokudns.com"}]""");

        assertThatThrownBy(() -> service.provision(HOST, TARGET))
            .isInstanceOf(NetlifyDnsException.class)
            .hasMessageContaining("already points at someone-else.herokudns.com");
        assertThat(requests).containsExactly("GET /dns_zones/zone-1/dns_records");   // no POST
    }

    @Test
    void surfacesNetlifyErrorDetailOnFailure() {
        stub("GET", 200, "[]");
        stub("POST", 422, """
            {"code":422,"message":"hostname is not in the zone"}""");

        assertThatThrownBy(() -> service.provision(HOST, TARGET))
            .isInstanceOf(NetlifyDnsException.class)
            .hasMessageContaining("422")
            .hasMessageContaining("hostname is not in the zone");
    }

    @Test
    void isNotConfiguredWithoutTokenOrZone() {
        NetlifyDnsService unconfigured =
            new NetlifyDnsService(new NetlifyProperties(), WebClient.builder().build());

        assertThat(unconfigured.isConfigured()).isFalse();
        assertThatThrownBy(() -> unconfigured.provision(HOST, TARGET))
            .isInstanceOf(NetlifyDnsException.class)
            .hasMessageContaining("NETLIFY_API_KEY");
    }
}
