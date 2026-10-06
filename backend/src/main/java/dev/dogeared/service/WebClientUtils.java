package dev.dogeared.service;

import com.fasterxml.jackson.annotation.JsonProperty;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.KeyStorePrefix;
import dev.dogeared.model.egifter.EGifterAccountBalance;
import dev.dogeared.model.egifter.EGifterOrdersRequest;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.core.io.buffer.DataBuffer;
import org.springframework.core.io.buffer.DataBufferUtils;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.http.client.reactive.ReactorClientHttpConnector;
import org.springframework.web.reactive.function.client.WebClient;
import org.springframework.web.util.HtmlUtils;
import reactor.core.publisher.Mono;
import reactor.netty.http.client.HttpClient;
import reactor.netty.transport.ProxyProvider;
import reactor.util.retry.Retry;

import java.io.IOException;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

public class WebClientUtils {

    private static final String BROWSER_USER_AGENT = "Mozilla/5.0 (compatible; Application/1.0)";
    private static final String API_USER_AGENT = "SCMUserValidationService/1.0";
    private static final int MAX_IN_MEMORY_SIZE = 10 * 1024 * 1024; // 10MB limit

    private static final Logger log = LoggerFactory.getLogger(WebClientUtils.class);

    public static String getBaseUrl(HttpServletRequest request) {
        return getBaseUrl(request, true);
    }

    public static String getBaseUrl(HttpServletRequest request, boolean encode) {
        // Extract base URL from request and encode it for safe use
        String baseUrl = request.getRequestURL().substring(
            0, request.getRequestURL().lastIndexOf(request.getRequestURI())
        );
        String escapeBaseUrl = HtmlUtils.htmlEscape(baseUrl);
        if (encode) {
            return URLEncoder.encode(escapeBaseUrl, StandardCharsets.UTF_8);
        } else {
            return escapeBaseUrl;
        }
    }

    /**
     * Creates a WebClient with configurable base URL and headers
     * 
     * @param baseUrl Optional base URL for the WebClient
     * @param headers Map of header names to values (optional)
     * @param enableLargeMemorySize Whether to enable large in-memory size for content fetching
     * @return Configured WebClient instance
     */
    public static WebClient createWebClient(
        String baseUrl, Map<String, String> headers, boolean enableLargeMemorySize
    ) {
        WebClient.Builder builder = WebClient.builder();

        // Set base URL if provided
        if (baseUrl != null && !baseUrl.trim().isEmpty()) {
            builder.baseUrl(baseUrl);
        }
        
        // Add headers if provided
        if (headers != null && !headers.isEmpty()) {
            headers.forEach(builder::defaultHeader);
        }
        
        // Configure codec settings for content fetching
        if (enableLargeMemorySize) {
            builder.codecs(configurer -> configurer.defaultCodecs().maxInMemorySize(MAX_IN_MEMORY_SIZE));
        }
        
        return builder.build();
    }

    /**
     * Gets an EGifter bearer token, caching it in Redis
     */
    public static String getEGifterBearerToken(
        ConfigProperties configProperties, RedisTemplate<String, String> redisTemplate
    ) {
        String eGifterKey = KeyStorePrefix.EGIFTER + ":" + "egifter-bearer-token";
        String cachedToken = redisTemplate.opsForValue().get(eGifterKey);
        if (cachedToken != null) {
            return cachedToken;
        }
        
        try {
            ConfigProperties.EGifter eGifterConfig = configProperties.getEGifter();
            ConfigProperties.QuotaGuard quotaGuardConfig = configProperties.getQuotaGuard();
            WebClient.Builder builder = WebClient.builder();
            configureProxy(quotaGuardConfig, builder);
            WebClient webClient = builder
                .baseUrl(eGifterConfig.getApiBaseUrl())
                .build();

            EGifterTokenResponse response = webClient
                .post()
                .uri("/v1/Tokens")
                .header("Email", eGifterConfig.getApiEmail())
                .header("AccessToken", eGifterConfig.getApiAccessToken())
                .retrieve()
                .bodyToMono(EGifterTokenResponse.class)
                .timeout(Duration.ofSeconds(10))
                .retryWhen(createApiRetrySpec())
                .block();
            
            if (response != null && response.getValue() != null) {
                // Store in Redis with expiration
                redisTemplate.opsForValue().set(
                    eGifterKey,
                    response.getValue(), 
                    response.getExpiresIn(), 
                    TimeUnit.MINUTES
                );
                return response.getValue();
            }
            
            throw new RuntimeException("Failed to get EGifter bearer token: empty response");
            
        } catch (Exception e) {
            throw new RuntimeException("Failed to get EGifter bearer token", e);
        }
    }

    /**
     * Gets the eGifter prize-fund balance held in one currency.
     */
    public static EGifterAccountBalance getEGifterAccountBalance(
        String bearerToken, String currencyCode, ConfigProperties configProperties
    ) {
        try {
            ConfigProperties.EGifter eGifterConfig = configProperties.getEGifter();
            WebClient.Builder builder = WebClient.builder();
            configureProxy(configProperties.getQuotaGuard(), builder);
            WebClient webClient = builder
                .baseUrl(eGifterConfig.getApiBaseUrl())
                .build();

            return webClient
                .get()
                .uri(uri -> uri.path("/v1/AccountBalance").queryParam("CurrencyCode", currencyCode).build())
                .header("Authorization", "Bearer " + bearerToken)
                .retrieve()
                .bodyToMono(EGifterAccountBalance.class)
                .timeout(Duration.ofSeconds(10))
                .retryWhen(createApiRetrySpec())
                .block();
        } catch (Exception e) {
            throw new RuntimeException("Failed to get EGifter account balance for " + currencyCode, e);
        }
    }

    /**
     * Creates an EGifter order using the provided bearer token and order request
     */
    public static EGifterOrdersResponse createEGifterOrder(
        String bearerToken, EGifterOrdersRequest orderRequest, ConfigProperties configProperties
    ) {
        try {
            ConfigProperties.EGifter eGifterConfig = configProperties.getEGifter();
            ConfigProperties.QuotaGuard quotaGuardConfig = configProperties.getQuotaGuard();
            WebClient.Builder builder = WebClient.builder();
            configureProxy(quotaGuardConfig, builder);
            WebClient webClient = builder
                .baseUrl(eGifterConfig.getApiBaseUrl())
                .build();
            
            EGifterOrdersResponse response = webClient
                .post()
                .uri("/v1/Orders")
                .header("Authorization", "Bearer " + bearerToken)
                .header("Content-Type", "application/json")
                .bodyValue(orderRequest)
                .retrieve()
                .bodyToMono(EGifterOrdersResponse.class)
                .timeout(Duration.ofSeconds(30))
                .retryWhen(createApiRetrySpec())
                .block();
            
            return response;
            
        } catch (Exception e) {
            throw new RuntimeException("Failed to create EGifter order", e);
        }
    }

    /**
     * Creates a WebClient for general content fetching (GitHub raw files, etc.)
     */
    public static WebClient createContentFetchingWebClient() {
        return createWebClient(null,
            Map.of("User-Agent", BROWSER_USER_AGENT, "Accept", "*/*"), 
            true);
    }

    /**
     * Creates a WebClient for GitHub API calls
     */
    public static WebClient createGitHubApiWebClient(String apiBaseUrl) {
        return createWebClient(apiBaseUrl,
            Map.of("User-Agent", API_USER_AGENT, "Accept", "application/vnd.github.v3+json"), 
            false);
    }

    /**
     * Creates a WebClient for GitLab GraphQL API calls
     */
    public static WebClient createGitLabGraphQLWebClient(String graphqlBaseUrl, String accessToken) {
        return createWebClient(graphqlBaseUrl,
            Map.of("User-Agent", API_USER_AGENT, 
                   "Authorization", "Bearer " + accessToken,
                   "Content-Type", "application/json"), 
            false);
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

    public static void configureProxy(ConfigProperties.QuotaGuard quotaGuardConfig, WebClient.Builder builder) {
        if (quotaGuardConfig != null && quotaGuardConfig.getHost() != null) {
            log.debug("Configuring QuotaGuard proxy for WebClient: {}:{}",
                    quotaGuardConfig.getHost(), quotaGuardConfig.getPort()
            );
            HttpClient httpClient = HttpClient.create()
                .proxy(proxy -> proxy
                    .type(ProxyProvider.Proxy.HTTP)
                    .host(quotaGuardConfig.getHost())
                    .port(quotaGuardConfig.getPort())
                    .username(quotaGuardConfig.getUsername())
                    .password(s -> quotaGuardConfig.getPassword())
                );

            ReactorClientHttpConnector connector = new ReactorClientHttpConnector(httpClient);
            builder.clientConnector(connector);
        }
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

    /**
     * Response class for EGifter token API
     */
    public static class EGifterTokenResponse {
        @JsonProperty("expiresIn")
        private Long expiresIn;
        
        @JsonProperty("value")
        private String value;
        
        public Long getExpiresIn() {
            return expiresIn;
        }
        
        public void setExpiresIn(Long expiresIn) {
            this.expiresIn = expiresIn;
        }
        
        public String getValue() {
            return value;
        }
        
        public void setValue(String value) {
            this.value = value;
        }
    }
}