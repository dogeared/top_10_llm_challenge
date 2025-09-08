package dev.dogeared.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.reactive.function.client.WebClientResponseException;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.regex.Pattern;

@Service
public class GitlabSCMUserValidationService implements SCMUserValidation {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private final WebClient webClient;
    private final WebClient graphqlWebClient;
    private final ConfigProperties configProperties;

    Logger log = LoggerFactory.getLogger(GitlabSCMUserValidationService.class);

    public GitlabSCMUserValidationService(ConfigProperties configProperties) {
        this.configProperties = configProperties;
        
        // WebClient for general content fetching
        this.webClient = WebClient.builder()
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; Application/1.0)")
                .defaultHeader("Accept", "*/*")
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)) // 10MB limit
                .build();
        
        // WebClient specifically for GitLab GraphQL API calls
        this.graphqlWebClient = WebClient.builder()
                .baseUrl(configProperties.getApplication().getScm().getGitlab().getGraphqlBaseUrl())
                .defaultHeader("User-Agent", "SCMUserValidationService/1.0")
                .defaultHeader("Authorization", "Bearer " + configProperties.getApplication().getScm().getGitlab().getAccessToken())
                .defaultHeader("Content-Type", "application/json")
                .build();
        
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
                    .retryWhen(Retry.backoff(3, Duration.ofMillis(1000))
                            .maxBackoff(Duration.ofSeconds(5))
                            .filter(throwable -> {
                                // Retry on server errors and network issues, but not rate limiting or client errors
                                if (throwable instanceof WebClientResponseException) {
                                    WebClientResponseException ex = (WebClientResponseException) throwable;
                                    int statusCode = ex.getStatusCode().value();
                                    // Don't retry on 4xx except for 429 (Too Many Requests)
                                    return statusCode >= 500 || statusCode == 429;
                                }
                                return throwable instanceof IOException || throwable.getCause() instanceof IOException;
                            })
                            .onRetryExhaustedThrow((retryBackoffSpec, retrySignal) -> {
                                log.warn("GitLab GraphQL API retry exhausted for user: {} after {} attempts", username, retrySignal.totalRetries() + 1);
                                return retrySignal.failure();
                            })
                    )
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
            String content = webClient
                .get()
                .uri(urlString)
                .retrieve()
                .onStatus(status -> status.isError(), response -> {
                    log.error("HTTP error {} when fetching URL: {}", response.statusCode(), urlString);
                    return Mono.error(new IOException("HTTP " + response.statusCode()));
                })
                .bodyToFlux(DataBuffer.class)
                .scan(new ByteAccumulator(maxBytes), (accumulator, buffer) -> {
                    if (accumulator.isComplete()) {
                        // Already have enough data, release buffer and return accumulator unchanged
                        DataBufferUtils.release(buffer);
                        return accumulator;
                    }
                    
                    int available = buffer.readableByteCount();
                    int remaining = maxBytes - accumulator.size();
                    int toRead = Math.min(available, remaining);
                    
                    if (toRead > 0) {
                        byte[] bytes = new byte[toRead];
                        buffer.read(bytes);
                        accumulator.append(bytes);
                    }
                    
                    DataBufferUtils.release(buffer);
                    return accumulator;
                })
                .filter(accumulator -> accumulator.isComplete() || accumulator.size() > 0)
                .next() // Take first accumulator with data
                .timeout(Duration.ofSeconds(10))
                .map(accumulator -> {
                    String result = new String(accumulator.getBytes(), StandardCharsets.UTF_8);
                    log.debug("Successfully fetched {} bytes from URL: {}", accumulator.size(), urlString);
                    return result;
                })
                .timeout(Duration.ofSeconds(10))
                .retryWhen(Retry.backoff(3, Duration.ofMillis(500))
                    .maxBackoff(Duration.ofSeconds(2))
                    .filter(throwable -> {
                        // Retry on IO exceptions and 5xx server errors, but not 4xx client errors
                        if (throwable instanceof WebClientResponseException) {
                            WebClientResponseException ex = (WebClientResponseException) throwable;
                            return ex.getStatusCode().is5xxServerError();
                        }
                        return throwable instanceof IOException || throwable.getCause() instanceof IOException;
                    })
                    .onRetryExhaustedThrow((retryBackoffSpec, retrySignal) -> {
                        log.warn("Retry exhausted for URL: {} after {} attempts", urlString, retrySignal.totalRetries() + 1);
                        return retrySignal.failure();
                    })
                )
                .doOnError(error -> log.error("Failed to fetch URL: {} - {}", urlString, error.getMessage()))
                .block();
            
            return content;
            
        } catch (Exception e) {
            log.error("Error fetching content from URL {}: {}", urlString, e.getMessage());
            throw new IOException("Failed to fetch content: " + e.getMessage(), e);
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

    private static class ByteAccumulator {
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        private final int maxBytes;
        private boolean complete = false;

        ByteAccumulator() {
            this.maxBytes = Integer.MAX_VALUE;
        }

        ByteAccumulator(int maxBytes) {
            this.maxBytes = maxBytes;
        }

        void append(byte[] bytes) {
            if (complete) return;
            
            int spaceLeft = maxBytes - buffer.size();
            int toWrite = Math.min(bytes.length, spaceLeft);
            
            if (toWrite > 0) {
                buffer.write(bytes, 0, toWrite);
            }
            
            if (buffer.size() >= maxBytes) {
                complete = true;
            }
        }

        boolean isComplete() {
            return complete;
        }

        int size() {
            return buffer.size();
        }

        byte[] getBytes() {
            return buffer.toByteArray();
        }
    }
}
