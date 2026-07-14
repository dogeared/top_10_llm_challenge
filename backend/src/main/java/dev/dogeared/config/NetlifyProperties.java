package dev.dogeared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Netlify DNS config, for pointing an event's hostname at the CNAME Heroku hands back.
 *
 * <p>Unset by default: with no token/zone the console still works, and the Netlify Provision
 * button is simply disabled and says why — the same degrade-don't-crash posture as
 * {@link HerokuProperties}.
 *
 * <p>The zone is the one hosting {@code snykchallenge.io}; find its id with
 * {@code GET https://api.netlify.com/api/v1/dns_zones}.
 */
@Component
@ConfigurationProperties(prefix = "netlify")
public class NetlifyProperties {

    /** Netlify personal access token. Grants DNS write on the zone — treat as a secret. */
    private String apiKey;

    /** The DNS zone hosting the event domain suffix (snykchallenge.io). */
    private String zoneId;

    private String apiBaseUrl = "https://api.netlify.com/api/v1";

    /** TTL for created CNAME records, in seconds. */
    private int recordTtl = 3600;

    /** True when the Netlify API can actually be called. */
    public boolean isConfigured() {
        return hasText(apiKey) && hasText(zoneId);
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    public String getApiKey() {
        return apiKey;
    }

    public void setApiKey(String apiKey) {
        this.apiKey = apiKey;
    }

    public String getZoneId() {
        return zoneId;
    }

    public void setZoneId(String zoneId) {
        this.zoneId = zoneId;
    }

    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public int getRecordTtl() {
        return recordTtl;
    }

    public void setRecordTtl(int recordTtl) {
        this.recordTtl = recordTtl;
    }
}
