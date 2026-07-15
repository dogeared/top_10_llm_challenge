package dev.dogeared.admin.service;

import dev.dogeared.config.HerokuProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.JsonNodeFactory;
import tools.jackson.databind.node.ObjectNode;

import java.util.Locale;
import java.util.Optional;

/**
 * Custom domains for an event, via the Heroku Platform API.
 *
 * <p>Every event is served by the same Heroku app and partitioned by subdomain, so provisioning an
 * event means attaching {@code <event>.snykchallenge.io} to that app. Heroku answers with a
 * {@code cname} target, which is what then has to be pointed at it in DNS (the Netlify half).
 *
 * <p>The CNAME is deliberately <b>not</b> stored on the event: it is Heroku's data, and a stale
 * copy in Redis would be worse than no copy. Only the hostname is persisted; the CNAME is read
 * back from Heroku on demand.
 */
@Service
public class HerokuDomainService {

    /**
     * What Heroku knows about a domain. {@code cname} is the DNS target to point at;
     * {@code acmStatus} is the ACM (TLS cert) state, which only advances once DNS actually
     * resolves — so it is the thing worth re-checking after the Netlify record exists.
     * {@code acmStatusReason} carries Heroku's explanation when ACM is failing.
     */
    public record Domain(String hostname, String cname, String status,
                         String acmStatus, String acmStatusReason) {

        /** True once Heroku has issued the cert — i.e. DNS resolved and the domain is live. */
        public boolean isCertificateIssued() {
            return "cert issued".equalsIgnoreCase(acmStatus);
        }

        /** One line fit for the console. */
        public String describeAcm() {
            if (acmStatus == null || acmStatus.isBlank()) {
                return "pending (no ACM status yet)";
            }
            return (acmStatusReason == null || acmStatusReason.isBlank())
                ? acmStatus
                : acmStatus + " — " + acmStatusReason;
        }
    }

    /** Heroku's API is versioned by Accept header, not by URL. */
    private static final MediaType HEROKU_V3 =
        MediaType.parseMediaType("application/vnd.heroku+json; version=3");

    private static final Logger log = LoggerFactory.getLogger(HerokuDomainService.class);

    private final HerokuProperties props;
    private final WebClient webClient;

    @Autowired
    public HerokuDomainService(HerokuProperties props) {
        this(props, WebClient.builder().build());
    }

    // Visible for testing: inject a WebClient pointed at a stub server.
    HerokuDomainService(HerokuProperties props, WebClient webClient) {
        this.props = props;
        this.webClient = webClient;
    }

    /** False when no API token / app name is configured; the console disables Provision and says so. */
    public boolean isConfigured() {
        return props.isConfigured();
    }

    /** The suffix event hostnames are minted under, for the console's helper text. */
    public String domainSuffix() {
        return props.getDomainSuffix();
    }

    /** The hostname an event gets by default: {@code <event>.<domain-suffix>}. */
    public String hostnameFor(String eventName) {
        if (eventName == null || eventName.isBlank()) {
            return "";
        }
        // Event names are free text in Redis but a hostname label is not: lowercase, and anything
        // that isn't a-z/0-9 collapses to the hyphen DNS actually allows.
        String label = eventName.trim().toLowerCase(Locale.ROOT)
            .replaceAll("[^a-z0-9]+", "-")
            .replaceAll("^-+|-+$", "");
        return label.isEmpty() ? "" : label + "." + props.getDomainSuffix();
    }

    /** The domain as Heroku currently has it, or empty if it isn't attached to the app. */
    public Optional<Domain> find(String hostname) {
        requireConfigured();
        try {
            JsonNode body = webClient.get()
                .uri(props.getApiBaseUrl() + "/apps/{app}/domains/{hostname}",
                    props.getAppName(), hostname)
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.getApiKey())
                .accept(HEROKU_V3)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block();
            return Optional.ofNullable(body).map(HerokuDomainService::toDomain);
        } catch (WebClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return Optional.empty();
            }
            throw failure("look up", hostname, e);
        }
    }

    /**
     * Attach the hostname to the Heroku app and return its CNAME target.
     *
     * <p>Idempotent: Heroku rejects a duplicate with 422, which we treat as success and read the
     * existing domain back — re-pressing Provision should not be an error.
     *
     * <p>The body sends {@code sni_endpoint: null} explicitly, not just an omitted key. Once an app
     * has any SNI endpoints (this one has one per ACM cert), the Platform API rejects a create that
     * omits the field with {@code 422 "Require params: sni_endpoint."}. Null means "no manual
     * endpoint — let ACM auto-manage the cert", which is what the Heroku CLI sends. A NullNode in an
     * ObjectNode always serializes as {@code null}, independent of any Jackson non-null config.
     */
    public Domain provision(String hostname) {
        requireConfigured();
        ObjectNode requestBody = JsonNodeFactory.instance.objectNode();
        requestBody.put("hostname", hostname);
        requestBody.putNull("sni_endpoint");
        try {
            JsonNode body = webClient.post()
                .uri(props.getApiBaseUrl() + "/apps/{app}/domains", props.getAppName())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.getApiKey())
                .accept(HEROKU_V3)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(requestBody)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block();
            if (body == null) {
                throw new HerokuDomainException("Heroku returned an empty response for " + hostname);
            }
            log.info("Provisioned Heroku domain {} on app {}", hostname, props.getAppName());
            return toDomain(body);
        } catch (WebClientResponseException e) {
            // Compare the code, not the enum: Spring 7 carries both UNPROCESSABLE_ENTITY and
            // UNPROCESSABLE_CONTENT for 422, and == against the wrong one silently never matches.
            if (e.getStatusCode().value() == 422) {
                // Already attached (to this app). Return what Heroku has rather than failing.
                Optional<Domain> existing = find(hostname);
                if (existing.isPresent()) {
                    log.info("Heroku domain {} already existed; returning it", hostname);
                    return existing.get();
                }
            }
            throw failure("provision", hostname, e);
        }
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new HerokuDomainException(
                "Heroku is not configured. Set HEROKU_API_KEY and HEROKU_APP_NAME.");
        }
    }

    private static Domain toDomain(JsonNode node) {
        return new Domain(
            text(node, "hostname"),
            text(node, "cname"),
            text(node, "status"),
            text(node, "acm_status"),
            text(node, "acm_status_reason"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return (v.isMissingNode() || v.isNull()) ? null : v.asText();
    }

    /** Heroku puts a human-readable reason in the body; surface it instead of a bare status code. */
    private HerokuDomainException failure(String action, String hostname, WebClientResponseException e) {
        String detail = e.getResponseBodyAsString();
        log.error("Failed to {} Heroku domain {} (HTTP {}): {}",
            action, hostname, e.getStatusCode().value(), detail);
        return new HerokuDomainException(
            "Could not %s %s (HTTP %d): %s".formatted(
                action, hostname, e.getStatusCode().value(), detail),
            e);
    }

    /** Anything that stopped a domain operation from completing. Carries a message fit for the UI. */
    public static class HerokuDomainException extends RuntimeException {
        public HerokuDomainException(String message) {
            super(message);
        }

        public HerokuDomainException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
