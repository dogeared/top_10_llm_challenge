package dev.dogeared.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.net.HttpURLConnection;
import java.net.URL;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class SCMUserValidationService {

    private static final Logger log = LoggerFactory.getLogger(SCMUserValidationService.class);
    private static final Pattern GITHUB_URL_PATTERN = Pattern.compile("https://github\\.com/([^/]+)");
    private static final Pattern GITHUB_RAW_URL_PATTERN = Pattern.compile("https://raw\\.githubusercontent\\.com/([^/]+)");
    
    private final ObjectMapper objectMapper;

    public SCMUserValidationService(ObjectMapper objectMapper) {
        this.objectMapper = objectMapper;
    }

    /**
     * Validates that a GitHub user account is older than the specified minimum days
     * 
     * @param url The GitHub URL to extract username from
     * @param minimumDays Minimum number of days since account creation
     * @return true if account is valid and older than minimum days, false otherwise
     * @throws IllegalArgumentException if URL is invalid or username cannot be extracted
     */
    public boolean validateGitHub(String url, int minimumDays) {
        if (url == null || url.trim().isEmpty()) {
            throw new IllegalArgumentException("URL cannot be null or empty");
        }

        if (minimumDays < 0) {
            throw new IllegalArgumentException("Minimum days must be non-negative");
        }

        try {
            String username = extractUsernameFromUrl(url);
            log.debug("Extracted username '{}' from URL: {}", username, url);
            
            GitHubUser user = fetchGitHubUser(username);
            if (user == null) {
                log.warn("GitHub user '{}' not found", username);
                return false;
            }
            
            return isAccountOldEnough(user.createdAt, minimumDays);
            
        } catch (Exception e) {
            log.error("Error validating GitHub user from URL '{}': {}", url, e.getMessage(), e);
            return false;
        }
    }

    /**
     * Extracts username from various GitHub URL formats
     */
    private String extractUsernameFromUrl(String url) {
        // Try github.com URL pattern first
        Matcher matcher = GITHUB_URL_PATTERN.matcher(url);
        if (matcher.find()) {
            return matcher.group(1);
        }
        
        // Try raw.githubusercontent.com URL pattern
        matcher = GITHUB_RAW_URL_PATTERN.matcher(url);
        if (matcher.find()) {
            return matcher.group(1);
        }
        
        throw new IllegalArgumentException("Cannot extract username from URL: " + url);
    }

    /**
     * Fetches GitHub user profile from the API
     */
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

    /**
     * Checks if account creation date is older than minimum days
     */
    private boolean isAccountOldEnough(String createdAt, int minimumDays) {
        try {
            LocalDateTime creationDate = LocalDateTime.parse(createdAt, DateTimeFormatter.ISO_DATE_TIME);
            LocalDateTime minimumDate = LocalDateTime.now().minus(minimumDays, ChronoUnit.DAYS);
            
            boolean isOldEnough = creationDate.isBefore(minimumDate);
            log.debug("Account created: {}, Minimum date: {}, Valid: {}", creationDate, minimumDate, isOldEnough);
            
            return isOldEnough;
        } catch (Exception e) {
            log.error("Error parsing created_at date '{}': {}", createdAt, e.getMessage());
            return false;
        }
    }

    /**
     * Simple data class to hold GitHub user information
     */
    private static class GitHubUser {
        final String username;
        final String createdAt;

        GitHubUser(String username, String createdAt) {
            this.username = username;
            this.createdAt = createdAt;
        }
    }
}