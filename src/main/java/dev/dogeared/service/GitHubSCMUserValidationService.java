package dev.dogeared.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class GitHubSCMUserValidationService implements SCMUserValidation {

    private final ObjectMapper objectMapper;

    Logger log = LoggerFactory.getLogger(GitHubSCMUserValidationService.class);

    public GitHubSCMUserValidationService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
        instances.put(SupportedSCM.GITHUB, this);
    }

    @Override
    public List<Pattern> getSCMPatterns() {
        return List.of(
            Pattern.compile("https://github\\.com/([^/]+)"),
            Pattern.compile("https://raw\\.githubusercontent\\.com/([^/]+)")
        );
    }

    private GitHubUser fetchGitHubUser(String username) throws IOException {
        String apiUrl = "https://api.github.com/users/" + username;
        log.debug("Fetching GitHub user profile from: {}", apiUrl);

        URL url = new URL(apiUrl);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);

        // Add headers for GitHub API
        connection.setRequestProperty("User-Agent", "SCMUserValidationService/1.0");
        connection.setRequestProperty("Accept", "application/vnd.github.v3+json");

        try {
            int responseCode = connection.getResponseCode();
            log.debug("GitHub API response code: {}", responseCode);

            if (responseCode == HttpURLConnection.HTTP_NOT_FOUND) {
                log.debug("GitHub user '{}' not found", username);
                return null;
            }

            if (responseCode != HttpURLConnection.HTTP_OK) {
                throw new IOException("GitHub API request failed with status " + responseCode + ": " + connection.getResponseMessage());
            }

            // Parse JSON response
            JsonNode jsonNode = objectMapper.readTree(connection.getInputStream());
            String createdAt = jsonNode.get("created_at").asText();

            log.debug("GitHub user '{}' created at: {}", username, createdAt);
            return new GitHubUser(username, createdAt);

        } finally {
            connection.disconnect();
        }
    }

    @Override
    public boolean isAccountOldEnough(String username, int minimumDays) {
        try {
            GitHubUser gitHubUser = fetchGitHubUser(username);
            LocalDateTime creationDate = LocalDateTime.parse(gitHubUser.createdAt, DateTimeFormatter.ISO_DATE_TIME);
            LocalDateTime minimumDate = LocalDateTime.now().minus(minimumDays, ChronoUnit.DAYS);

            // Account is old enough if it was created at or before the minimum date
            // Using isAfter with negation to handle edge cases better than isBefore
            boolean isOldEnough = !creationDate.isAfter(minimumDate);
            log.debug("Account created: {}, Minimum date: {}, Valid: {}", creationDate, minimumDate, isOldEnough);

            return isOldEnough;
        } catch (Exception e) {
            log.error("Error git github user: '{}': {}", username, e.getMessage());
            return false;
        }
    }

    @Override
    public String fetchContent(String urlString, int maxBytes) throws IOException {
        URL url = new URL(urlString);
        HttpURLConnection connection = (HttpURLConnection) url.openConnection();
        connection.setRequestMethod("GET");
        connection.setConnectTimeout(5000);
        connection.setReadTimeout(10000);

        // Add headers that browsers typically send
        connection.setRequestProperty("User-Agent", "Mozilla/5.0 (compatible; Application/1.0)");
        connection.setRequestProperty("Accept", "*/*");
        connection.setInstanceFollowRedirects(true);

        log.debug("Fetching URL: {}", urlString);

        try {
            int responseCode = connection.getResponseCode();
            log.debug("Response code: {}", responseCode);

            if (responseCode != HttpURLConnection.HTTP_OK) {
                String errorMessage = "HTTP " + responseCode + " - " + connection.getResponseMessage();
                log.error("Failed to fetch URL {}: {}", urlString, errorMessage);
                throw new IOException(errorMessage);
            }

            try (InputStream inputStream = new BufferedInputStream(connection.getInputStream())) {
                byte[] buffer = new byte[maxBytes];
                int bytesRead = 0;
                int totalBytesRead = 0;

                while (totalBytesRead < maxBytes && (bytesRead = inputStream.read(buffer, totalBytesRead, maxBytes - totalBytesRead)) != -1) {
                    totalBytesRead += bytesRead;
                }

                log.debug("Successfully read {} bytes from URL", totalBytesRead);
                return new String(buffer, 0, totalBytesRead, StandardCharsets.UTF_8);
            }
        } finally {
            connection.disconnect();
        }
    }

    private static class GitHubUser {
        final String username;
        final String createdAt;

        GitHubUser(String username, String createdAt) {
            this.username = username;
            this.createdAt = createdAt;
        }
    }
}
