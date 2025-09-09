package dev.dogeared.service;

import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.web.reactive.function.client.WebClient;
import reactor.core.publisher.Mono;
import reactor.util.retry.Retry;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;

public class SCMWebClientUtils {

    private static final String BROWSER_USER_AGENT = "Mozilla/5.0 (compatible; Application/1.0)";
    private static final String API_USER_AGENT = "SCMUserValidationService/1.0";
    private static final int MAX_IN_MEMORY_SIZE = 10 * 1024 * 1024; // 10MB limit

    /**
     * Creates a WebClient for general content fetching (GitHub raw files, etc.)
     */
    public static WebClient createContentFetchingWebClient() {
        return WebClient.builder()
                .defaultHeader("User-Agent", BROWSER_USER_AGENT)
                .defaultHeader("Accept", "*/*")
                .codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(MAX_IN_MEMORY_SIZE))
                .build();
    }

    /**
     * Creates a WebClient for GitHub API calls
     */
    public static WebClient createGitHubApiWebClient(String apiBaseUrl) {
        return WebClient.builder()
                .baseUrl(apiBaseUrl)
                .defaultHeader("User-Agent", API_USER_AGENT)
                .defaultHeader("Accept", "application/vnd.github.v3+json")
                .build();
    }

    /**
     * Creates a WebClient for GitLab GraphQL API calls
     */
    public static WebClient createGitLabGraphQLWebClient(String graphqlBaseUrl, String accessToken) {
        return WebClient.builder()
                .baseUrl(graphqlBaseUrl)
                .defaultHeader("User-Agent", API_USER_AGENT)
                .defaultHeader("Authorization", "Bearer " + accessToken)
                .defaultHeader("Content-Type", "application/json")
                .build();
    }

    /**
     * Shared implementation for fetching content with streaming and byte limiting
     */
    public static String fetchContentWithStreaming(WebClient webClient, String urlString, int maxBytes) throws IOException {
        try {
            return webClient
                .get()
                .uri(urlString)
                .retrieve()
                .onStatus(status -> status.isError(), response -> {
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
                    return result;
                })
                .retryWhen(createRetrySpec(urlString))
                .block();
            
        } catch (Exception e) {
            throw new IOException("Failed to fetch content: " + e.getMessage(), e);
        }
    }

    /**
     * Creates a standard retry specification for HTTP requests
     */
    public static Retry createRetrySpec(String context) {
        return Retry.backoff(3, Duration.ofMillis(500))
            .maxBackoff(Duration.ofSeconds(2))
            .filter(throwable -> {
                // Retry on IO exceptions and 5xx server errors, but not 4xx client errors
                if (throwable instanceof org.springframework.web.reactive.function.client.WebClientResponseException) {
                    org.springframework.web.reactive.function.client.WebClientResponseException ex = 
                        (org.springframework.web.reactive.function.client.WebClientResponseException) throwable;
                    return ex.getStatusCode().is5xxServerError();
                }
                return throwable instanceof IOException || throwable.getCause() instanceof IOException;
            })
            .onRetryExhaustedThrow((retryBackoffSpec, retrySignal) -> {
                return retrySignal.failure();
            });
    }

    /**
     * Creates a retry specification for API calls (includes 429 retry)
     */
    public static Retry createApiRetrySpec() {
        return Retry.backoff(3, Duration.ofMillis(1000))
            .maxBackoff(Duration.ofSeconds(5))
            .filter(throwable -> {
                // Retry on server errors and network issues, but not rate limiting or client errors
                if (throwable instanceof org.springframework.web.reactive.function.client.WebClientResponseException) {
                    org.springframework.web.reactive.function.client.WebClientResponseException ex = 
                        (org.springframework.web.reactive.function.client.WebClientResponseException) throwable;
                    int statusCode = ex.getStatusCode().value();
                    // Don't retry on 4xx except for 429 (Too Many Requests)
                    return statusCode >= 500 || statusCode == 429;
                }
                return throwable instanceof IOException || throwable.getCause() instanceof IOException;
            })
            .onRetryExhaustedThrow((retryBackoffSpec, retrySignal) -> {
                return retrySignal.failure();
            });
    }

    /**
     * Shared ByteAccumulator class for streaming content with byte limits
     */
    public static class ByteAccumulator {
        private final java.io.ByteArrayOutputStream buffer = new java.io.ByteArrayOutputStream();
        private final int maxBytes;
        private boolean complete = false;

        public ByteAccumulator() {
            this.maxBytes = Integer.MAX_VALUE;
        }

        public ByteAccumulator(int maxBytes) {
            this.maxBytes = maxBytes;
        }

        public void append(byte[] bytes) {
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

        public boolean isComplete() {
            return complete;
        }

        public int size() {
            return buffer.size();
        }

        public byte[] getBytes() {
            return buffer.toByteArray();
        }
    }
}