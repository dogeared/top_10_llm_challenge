package dev.dogeared.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Config for chat-transcript persistence, bound from {@code application.transcripts.*}.
 * Always a bean (so the recorder can read the size caps even when disabled); the
 * datasource/store beans in {@link TranscriptPersistenceConfig} are gated on
 * {@link #enabled}. Ships DISABLED — turning it on requires a datasource url.
 */
@Component
@ConfigurationProperties(prefix = "application.transcripts")
public class TranscriptProperties {

    // Master switch. When false, no datasource is wired and capture is a no-op —
    // the app boots exactly as it did before this feature.
    private boolean enabled = false;
    // Hard cap on rows per session (runaway guard). ~tens is typical.
    private int maxMessages = 500;
    // Per-message content is truncated to this many characters (bounds Postgres
    // growth and trims accidental PII dumps).
    private int maxCharsPerMessage = 4000;
    private final Datasource datasource = new Datasource();

    public boolean isEnabled() {
        return enabled;
    }

    public void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    public int getMaxMessages() {
        return maxMessages;
    }

    public void setMaxMessages(int maxMessages) {
        this.maxMessages = maxMessages;
    }

    public int getMaxCharsPerMessage() {
        return maxCharsPerMessage;
    }

    public void setMaxCharsPerMessage(int maxCharsPerMessage) {
        this.maxCharsPerMessage = maxCharsPerMessage;
    }

    public Datasource getDatasource() {
        return datasource;
    }

    public static class Datasource {
        // JDBC url. On Heroku, bridge from the buildpack-provided JDBC_DATABASE_URL.
        private String url;
        private String username;
        private String password;
        // essential-0 allows 20 connections; keep the pool small on a single dyno.
        private int maxPoolSize = 5;

        public String getUrl() {
            return url;
        }

        public void setUrl(String url) {
            this.url = url;
        }

        public String getUsername() {
            return username;
        }

        public void setUsername(String username) {
            this.username = username;
        }

        public String getPassword() {
            return password;
        }

        public void setPassword(String password) {
            this.password = password;
        }

        public int getMaxPoolSize() {
            return maxPoolSize;
        }

        public void setMaxPoolSize(int maxPoolSize) {
            this.maxPoolSize = maxPoolSize;
        }
    }
}
