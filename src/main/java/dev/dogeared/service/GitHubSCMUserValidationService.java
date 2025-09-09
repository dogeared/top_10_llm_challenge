package dev.dogeared.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;

import java.io.IOException;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class GitHubSCMUserValidationService implements SCMUserValidation {

    private final ObjectMapper objectMapper;
    private final WebClient webClient;
    private final WebClient apiWebClient;
    private final ConfigProperties configProperties;

    Logger log = LoggerFactory.getLogger(GitHubSCMUserValidationService.class);

    public GitHubSCMUserValidationService(ConfigProperties configProperties) {
        this.configProperties = configProperties;

        this.objectMapper = new ObjectMapper();
        
        // WebClient for general content fetching (GitHub raw files, etc.)
        this.webClient = SCMWebClientUtils.createContentFetchingWebClient();
        
        // WebClient specifically for GitHub API calls
        this.apiWebClient = SCMWebClientUtils.createGitHubApiWebClient(
            configProperties.getApplication().getScm().getGithub().getApiBaseUrl()
        );
        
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
        String apiPath = "/users/" + username;
        log.debug(
            "Fetching GitHub user profile from: {}}{}",
            this.configProperties.getApplication().getScm().getGithub().getApiBaseUrl(), apiPath
        );

        try {
            JsonNode jsonNode = apiWebClient
                    .get()
                    .uri(apiPath)
                    .retrieve()
                    .onStatus(status -> status.isError() && !status.equals(HttpStatus.NOT_FOUND), response -> {
                        log.error("GitHub API error {} for user: {}", response.statusCode(), username);
                        String message = "GitHub API request failed with status " + response.statusCode();
                        if (HttpStatus.FORBIDDEN.equals(response.statusCode())) {
                            message += ": rate limit exceeded";
                        }
                        return Mono.error(new IOException(message));
                    })
                    .bodyToMono(JsonNode.class)
                    .timeout(Duration.ofSeconds(10))
                    .retryWhen(SCMWebClientUtils.createApiRetrySpec())
                    .doOnSuccess(result -> {
                        if (result != null) {
                            String createdAt = result.get("created_at").asText();
                            log.debug("GitHub user '{}' created at: {}", username, createdAt);
                        }
                    })
                    .doOnError(error -> {
                        if (error instanceof WebClientResponseException) {
                            WebClientResponseException ex = (WebClientResponseException) error;
                            if (ex.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
                                log.debug("GitHub user '{}' not found (404)", username);
                            } else {
                                log.error("Error fetching GitHub user {}: {}", username, error.getMessage());
                            }
                        } else {
                            log.error("Error fetching GitHub user {}: {}", username, error.getMessage());
                        }
                    })
                    .onErrorResume(throwable -> {
                        // Return empty Mono for 404 errors (user not found)
                        if (throwable instanceof WebClientResponseException) {
                            WebClientResponseException ex = (WebClientResponseException) throwable;
                            if (ex.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
                                return Mono.empty();
                            }
                        }
                        return Mono.error(throwable);
                    })
                    .block();

            if (jsonNode == null) {
                // This happens when we get a 404 (user not found) or other expected null case
                return null;
            }

            String createdAt = jsonNode.get("created_at").asText();
            return new GitHubUser(username, createdAt);

        } catch (Exception e) {
            // Check if it's a 404 error and return null instead of throwing
            if (e instanceof WebClientResponseException) {
                WebClientResponseException ex = (WebClientResponseException) e;
                if (ex.getStatusCode().equals(HttpStatus.NOT_FOUND)) {
                    log.debug("GitHub user '{}' not found", username);
                    return null;
                }
            }
            log.error("Error fetching GitHub user {}: {}", username, e.getMessage());
            throw new IOException("Failed to fetch GitHub user: " + e.getMessage(), e);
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
        log.debug("Fetching URL: {} (max {} bytes)", urlString, maxBytes);
        
        try {
            String content = SCMWebClientUtils.fetchContentWithStreaming(webClient, urlString, maxBytes);
            log.debug("Successfully fetched {} bytes from URL: {}", content.length(), urlString);
            return content;
        } catch (Exception e) {
            log.error("Error fetching content from URL {}: {}", urlString, e.getMessage());
            throw e;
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
