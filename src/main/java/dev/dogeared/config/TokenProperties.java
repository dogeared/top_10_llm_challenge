package dev.dogeared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Component
@ConfigurationProperties(prefix = "token")
public class TokenProperties {
    private long validityMs;

    public long getValidityMs() {
        return validityMs;
    }

    public void setValidityMs(long validityMs) {
        this.validityMs = validityMs;
    }
}