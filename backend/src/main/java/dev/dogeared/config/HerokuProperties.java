package dev.dogeared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Heroku Platform API config, for provisioning an event's custom domain from the admin console.
 *
 * <p>Unset by default: {@code HEROKU_API_KEY} / {@code HEROKU_APP_NAME} exist today only as GitHub
 * Actions secrets for the deploy, so the running app has neither. With them absent the console
 * still works — the Provision button is simply disabled and says why, rather than the app failing
 * to boot over a feature most environments don't use.
 *
 * <p>Mint a token with {@code heroku authorizations:create -d "admin console"} and set both as
 * config vars.
 */
@Component
@ConfigurationProperties(prefix = "heroku")
public class HerokuProperties {

    /** Platform API token. Grants write access to the app — treat as a secret. */
    private String apiKey;

    /** The Heroku app custom domains are attached to (the one serving every event). */
    private String appName;

    private String apiBaseUrl = "https://api.heroku.com";

    /** Event hostnames are minted as {@code <event>.<domainSuffix>}. */
    private String domainSuffix = "snykchallenge.io";

    /** True when the Platform API can actually be called. */
    public boolean isConfigured() {
        return hasText(apiKey) && hasText(appName);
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

    public String getAppName() {
        return appName;
    }

    public void setAppName(String appName) {
        this.appName = appName;
    }

    public String getApiBaseUrl() {
        return apiBaseUrl;
    }

    public void setApiBaseUrl(String apiBaseUrl) {
        this.apiBaseUrl = apiBaseUrl;
    }

    public String getDomainSuffix() {
        return domainSuffix;
    }

    public void setDomainSuffix(String domainSuffix) {
        this.domainSuffix = domainSuffix;
    }
}
