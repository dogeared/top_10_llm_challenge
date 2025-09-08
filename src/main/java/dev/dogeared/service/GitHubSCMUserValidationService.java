package dev.dogeared.service;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.http.HttpStatus;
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
        this.webClient = WebClient.builder()
                .defaultHeader("User-Agent", "Mozilla/5.0 (compatible; Application/1.0)")
                .defaultHeader("Accept", "*/*")
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(10 * 1024 * 1024)) // 10MB limit
                .build();
        
        // WebClient specifically for GitHub API calls
        this.apiWebClient = WebClient.builder()
                .baseUrl(configProperties.getApplication().getScm().getGithub().getApiBaseUrl())
                .defaultHeader("User-Agent", "SCMUserValidationService/1.0")
                .defaultHeader("Accept", "application/vnd.github.v3+json")
                .build();
        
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
                    .retryWhen(Retry.backoff(3, Duration.ofMillis(1000))
                            .maxBackoff(Duration.ofSeconds(5))
                            .filter(throwable -> {
                                // Retry on server errors and network issues, but not rate limiting or client errors
                                if (throwable instanceof WebClientResponseException) {
                                    WebClientResponseException ex = (WebClientResponseException) throwable;
                                    int statusCode = ex.getStatusCode().value();
                                    // Don't retry on 4xx (including 404) except for 429 (Too Many Requests)
                                    return statusCode >= 500 || statusCode == 429;
                                }
                                return throwable instanceof IOException || throwable.getCause() instanceof IOException;
                            })
                            .onRetryExhaustedThrow((retryBackoffSpec, retrySignal) -> {
                                log.warn("GitHub API retry exhausted for user: {} after {} attempts", username, retrySignal.totalRetries() + 1);
                                return retrySignal.failure();
                            })
                    )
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

    private static class GitHubUser {
        final String username;
        final String createdAt;

        GitHubUser(String username, String createdAt) {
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
