package dev.dogeared.admin.service;

import dev.dogeared.config.NetlifyProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import tools.jackson.databind.JsonNode;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * The DNS half of an event's custom domain: point {@code <event>.snykchallenge.io} at the CNAME
 * target Heroku handed back, by creating a CNAME record in the Netlify zone that hosts
 * snykchallenge.io.
 *
 * <p>This is what makes Heroku's ACM (TLS) provisioning able to complete — ACM only advances once
 * the hostname actually resolves, which is why the console's Check button is offered after this
 * step and not before.
 */
@Service
public class NetlifyDnsService {

    /** A CNAME record in the zone. {@code value} is the target it points at (Heroku's CNAME). */
    public record DnsRecord(String id, String hostname, String value) {
    }

    private static final String CNAME = "CNAME";
    private static final Logger log = LoggerFactory.getLogger(NetlifyDnsService.class);

    private final NetlifyProperties props;
    private final WebClient webClient;

    @Autowired
    public NetlifyDnsService(NetlifyProperties props) {
        this(props, WebClient.builder().build());
    }

    // Visible for testing: inject a WebClient pointed at a stub server.
    NetlifyDnsService(NetlifyProperties props, WebClient webClient) {
        this.props = props;
        this.webClient = webClient;
    }

    /** False when no token / zone is configured; the console disables Provision and says so. */
    public boolean isConfigured() {
        return props.isConfigured();
    }

    /**
     * The CNAME record for this hostname, if the zone already has one.
     *
     * <p>Netlify has no "get record by hostname" endpoint — the zone's records are listed and
     * filtered here.
     */
    public Optional<DnsRecord> find(String hostname) {
        requireConfigured();
        JsonNode records = get("/dns_zones/{zone}/dns_records", hostname);
        if (records == null || !records.isArray()) {
            return Optional.empty();
        }
        for (JsonNode record : records) {
            if (CNAME.equalsIgnoreCase(text(record, "type"))
                && hostname.equalsIgnoreCase(text(record, "hostname"))) {
                return Optional.of(toRecord(record));
            }
        }
        return Optional.empty();
    }

    /**
     * Point {@code hostname} at {@code target} with a CNAME record.
     *
     * <p>Idempotent, and deliberately so at the level of the record's <em>value</em>: if a CNAME
     * already exists for this hostname it is returned as-is rather than duplicated. A record whose
     * target no longer matches Heroku's CNAME is reported, not silently rewritten — quietly
     * repointing production DNS is not something a button press should do.
     */
    public DnsRecord provision(String hostname, String target) {
        requireConfigured();
        Optional<DnsRecord> existing = find(hostname);
        if (existing.isPresent()) {
            DnsRecord record = existing.get();
            if (!target.equalsIgnoreCase(record.value())) {
                throw new NetlifyDnsException(
                    "%s already points at %s, not %s. Remove the record in Netlify if that is wrong."
                        .formatted(hostname, record.value(), target));
            }
            log.info("Netlify CNAME {} -> {} already existed; returning it", hostname, target);
            return record;
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("type", CNAME);
        body.put("hostname", hostname);
        body.put("value", target);
        body.put("ttl", props.getRecordTtl());

        try {
            JsonNode created = webClient.post()
                .uri(props.getApiBaseUrl() + "/dns_zones/{zone}/dns_records", props.getZoneId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.getApiKey())
                .accept(MediaType.APPLICATION_JSON)
                .contentType(MediaType.APPLICATION_JSON)
                .bodyValue(body)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block();
            if (created == null) {
                throw new NetlifyDnsException("Netlify returned an empty response for " + hostname);
            }
            log.info("Created Netlify CNAME {} -> {}", hostname, target);
            return toRecord(created);
        } catch (WebClientResponseException e) {
            throw failure("create the DNS record for", hostname, e);
        }
    }

    private JsonNode get(String path, String hostname) {
        try {
            return webClient.get()
                .uri(props.getApiBaseUrl() + path, props.getZoneId())
                .header(HttpHeaders.AUTHORIZATION, "Bearer " + props.getApiKey())
                .accept(MediaType.APPLICATION_JSON)
                .retrieve()
                .bodyToMono(JsonNode.class)
                .block();
        } catch (WebClientResponseException e) {
            if (e.getStatusCode().value() == 404) {
                return null;
            }
            throw failure("list the DNS records for", hostname, e);
        }
    }

    private void requireConfigured() {
        if (!isConfigured()) {
            throw new NetlifyDnsException(
                "Netlify is not configured. Set NETLIFY_API_KEY and NETLIFY_ZONE_ID.");
        }
    }

    private static DnsRecord toRecord(JsonNode node) {
        return new DnsRecord(text(node, "id"), text(node, "hostname"), text(node, "value"));
    }

    private static String text(JsonNode node, String field) {
        JsonNode v = node.path(field);
        return (v.isMissingNode() || v.isNull()) ? null : v.asText();
    }

    /** Netlify explains itself in the body; surface that rather than a bare status code. */
    private NetlifyDnsException failure(String action, String hostname, WebClientResponseException e) {
        String detail = e.getResponseBodyAsString();
        log.error("Failed to {} {} (HTTP {}): {}", action, hostname, e.getStatusCode().value(), detail);
        return new NetlifyDnsException(
            "Could not %s %s (HTTP %d): %s".formatted(
                action, hostname, e.getStatusCode().value(), detail),
            e);
    }

    /** Anything that stopped a DNS operation from completing. Carries a message fit for the UI. */
    public static class NetlifyDnsException extends RuntimeException {
        public NetlifyDnsException(String message) {
            super(message);
        }

        public NetlifyDnsException(String message, Throwable cause) {
            super(message, cause);
        }
    }
}
