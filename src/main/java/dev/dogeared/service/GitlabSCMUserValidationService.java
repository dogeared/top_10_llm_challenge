package dev.dogeared.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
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
public class GitlabSCMUserValidationService implements SCMUserValidation {

    private final ObjectMapper objectMapper;
    private final WebClient webClient;
    private final WebClient graphqlWebClient;
    private final ConfigProperties configProperties;

    Logger log = LoggerFactory.getLogger(GitlabSCMUserValidationService.class);

    public GitlabSCMUserValidationService(ConfigProperties configProperties, ObjectMapper objectMapper) {
        this.configProperties = configProperties;
        this.objectMapper = objectMapper;

        // WebClient for general content fetching
        this.webClient = WebClientUtils.createContentFetchingWebClient();

        // WebClient specifically for GitLab GraphQL API calls
        this.graphqlWebClient = WebClientUtils.createGitLabGraphQLWebClient(
            configProperties.getApplication().getScm().getGitlab().getGraphqlBaseUrl(),
            configProperties.getApplication().getScm().getGitlab().getAccessToken()
        );

        instances.put(SupportedSCM.GITLAB, this);
    }

    @Override
    public List<Pattern> getSCMPatterns() {
        return List.of(
            Pattern.compile("https://gitlab\\.com/([^/]+)")
        );
    }

    private GitlabUser fetchGitlabUser(String username) throws IOException {
        String graphqlQuery = String.format(
            "{\"query\": \"query {users(usernames: [\\\"%s\\\"]) {nodes {createdAt}}}\"}", 
            username
        );
        
        log.debug("Fetching GitLab user profile for: {} using GraphQL query", username);

        try {
            JsonNode response = graphqlWebClient
                    .post()
                    .contentType(MediaType.APPLICATION_JSON)
                    .bodyValue(graphqlQuery)
                    .retrieve()
                    .onStatus(status -> status.isError(), responseStatus -> {
                        log.error("GitLab GraphQL API error {} for user: {}", responseStatus.statusCode(), username);
                        String message = "GitLab GraphQL API request failed with status " + responseStatus.statusCode();
                        if (HttpStatus.FORBIDDEN.equals(responseStatus.statusCode())) {
                            message += ": rate limit exceeded or invalid token";
                        }
                        return Mono.error(new IOException(message));
                    })
                    .bodyToMono(JsonNode.class)
                    .timeout(Duration.ofSeconds(10))
                    .retryWhen(WebClientUtils.createApiRetrySpec())
                    .doOnSuccess(result -> {
                        if (result != null && result.has("data") && result.get("data").has("users")) {
                            JsonNode users = result.get("data").get("users").get("nodes");
                            if (users.isArray() && users.size() > 0) {
                                String createdAt = users.get(0).get("createdAt").asText();
                                log.debug("GitLab user '{}' created at: {}", username, createdAt);
                            } else {
                                log.debug("GitLab user '{}' not found in GraphQL response", username);
                            }
                        }
                    })
                    .doOnError(error -> {
                        if (error instanceof WebClientResponseException) {
                            WebClientResponseException ex = (WebClientResponseException) error;
                            log.error("Error fetching GitLab user {}: HTTP {}", username, ex.getStatusCode());
                        } else {
                            log.error("Error fetching GitLab user {}: {}", username, error.getMessage());
                        }
                    })
                    .block();

            if (response == null || !response.has("data") || !response.get("data").has("users")) {
                log.debug("GitLab user '{}' not found or invalid response structure", username);
                return null;
            }

            JsonNode users = response.get("data").get("users").get("nodes");
            if (!users.isArray() || users.size() == 0) {
                log.debug("GitLab user '{}' not found", username);
                return null;
            }

            String createdAt = users.get(0).get("createdAt").asText();
            return new GitlabUser(username, createdAt);

        } catch (Exception e) {
            log.error("Error fetching GitLab user {}: {}", username, e.getMessage());
            throw new IOException("Failed to fetch GitLab user: " + e.getMessage(), e);
        }
    }

    @Override
    public boolean isAccountOldEnough(String username, int minimumDays) {
        try {
            GitlabUser gitlabUser = fetchGitlabUser(username);
            if (gitlabUser == null) {
                log.debug("GitLab user '{}' not found, returning false", username);
                return false;
            }
            
            LocalDateTime creationDate = LocalDateTime.parse(gitlabUser.createdAt, DateTimeFormatter.ISO_DATE_TIME);
            LocalDateTime minimumDate = LocalDateTime.now().minus(minimumDays, ChronoUnit.DAYS);

            // Account is old enough if it was created at or before the minimum date
            boolean isOldEnough = !creationDate.isAfter(minimumDate);
            log.debug("GitLab account created: {}, Minimum date: {}, Valid: {}", creationDate, minimumDate, isOldEnough);

            return isOldEnough;
        } catch (Exception e) {
            log.error("Error checking GitLab user age for '{}': {}", username, e.getMessage());
            return false;
        }
    }

    @Override
    public String fetchContent(String urlString, int maxBytes) throws IOException {
        log.debug("Fetching URL: {} (max {} bytes)", urlString, maxBytes);
        
        try {
            String content = WebClientUtils.fetchContentWithStreaming(webClient, urlString, maxBytes);
            log.debug("Successfully fetched {} bytes from URL: {}", content.length(), urlString);
            return content;
        } catch (Exception e) {
            log.error("Error fetching content from URL {}: {}", urlString, e.getMessage());
            throw e;
        }
    }

    private static class GitlabUser {
        final String username;
        final String createdAt;

        GitlabUser(String username, String createdAt) {
            this.username = username;
            this.createdAt = createdAt;
        }
    }

}
