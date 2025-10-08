package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.Completion;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.security.Keys;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.data.redis.core.Cursor;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class TokenService {

    private final SecretKey secretKey;
    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    private final Logger log = LoggerFactory.getLogger(TokenService.class);

    public TokenService(
        ConfigProperties configProperties,
        RedisTemplate<String, String> redisTemplate,
        ObjectMapper objectMapper
    ) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
        // must be > 256 bits
        this.secretKey = Keys.hmacShaKeyFor(
            configProperties.getApplication().getTokens().getSharedSecret().getBytes(StandardCharsets.UTF_8)
        );
    }

    public String generateToken() {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + configProperties.getApplication().getTokens().getChallenge().getExpiration());
        
        return Jwts.builder()
                .issuedAt(now)
                .expiration(expiration)
                .signWith(secretKey)
                .compact();
    }

    public String generateCompletionToken(String completionId) {
        Date now = new Date();
        Date expiration = new Date(now.getTime() + configProperties.getApplication().getTokens().getCompletion().getExpiration());
        
        return Jwts.builder()
                .claim("completionId", completionId)
                .issuedAt(now)
                .expiration(expiration)
                .signWith(secretKey)
                .compact();
    }

    public boolean isTokenValid(String token) {
        if (token == null) {
            return false;
        }
        
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            
            return claims.getExpiration().after(new Date());
        } catch (Exception e) {
            return false;
        }
    }

    public String getCompletionIdFromToken(String token) {
        if (token == null) {
            return null;
        }
        
        try {
            Claims claims = Jwts.parser()
                    .verifyWith(secretKey)
                    .build()
                    .parseSignedClaims(token)
                    .getPayload();
            
            return claims.get("completionId", String.class);
        } catch (Exception e) {
            return null;
        }
    }

    // Methods moved from CompletionTokenService
    public String generateUniqueCompletionId() {
        return UUID.randomUUID().toString();
    }

    public void storeCompletionToken(String completionId, String jwt) {
        // Store with configurable expiration - completionId is key, jwt is value
        long expirationMs = configProperties.getApplication().getTokens().getCompletion().getExpiration();
        String orderSuccessKey =
            configProperties.getApplication().getKeyStorePrefixes().getOrderSuccess() +
            ":" + completionId;
        redisTemplate.opsForValue().set(orderSuccessKey, jwt, expirationMs, TimeUnit.MILLISECONDS);
    }

    public String getCompletionToken(String completionId) {
        String orderSuccessKey =
            configProperties.getApplication().getKeyStorePrefixes().getOrderSuccess() +
            ":" + completionId;
        return redisTemplate.opsForValue().get(orderSuccessKey);
    }

    public boolean isValidCompletionId(String completionId) {
        String orderSuccessKey =
            configProperties.getApplication().getKeyStorePrefixes().getOrderSuccess() +
            ":" + completionId;
        return redisTemplate.hasKey(orderSuccessKey);
    }

    public boolean hasUserAlreadyWonPrize(String key) {
        return redisTemplate.hasKey(key);
    }

    public void storePrizeCompletion(
        String key, String verifyUrl, String completionId,
        EGifterOrdersResponse egifterOrdersResponse
    ) {

        // Extract claim data from eGifter response
        EGifterOrdersResponse.ClaimData claimData =
            egifterOrdersResponse.getLineItems().getFirst().getClaimData().getFirst();

        // Create prize info object
        Completion.PrizeInfo prizeInfo = new Completion.PrizeInfo(
            egifterOrdersResponse.getId(),
            egifterOrdersResponse.getPoNumber(),
            claimData.getId(),
            claimData.getClaimLink(),
            claimData.getClaimLinkChallengeAnswer()
        );

        // Create completion object
        Completion completion = new Completion(verifyUrl, completionId, prizeInfo);

        try {
            String jsonValue = objectMapper.writeValueAsString(completion);
            // Store without expiration - prize completions are permanent records
            redisTemplate.opsForValue().set(key, jsonValue);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store prize completion record", e);
        }
    }

    public List<Completion> getCompletionsByPattern(String pattern, int limit) {
        List<Completion> completions = new ArrayList<>();
        List<String> keys = new ArrayList<>();

        // Use ScanOptions to match the pattern and iterate over the cursor
        try (Cursor<String> cursor = redisTemplate.scan(ScanOptions.scanOptions().match(pattern).build())) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }

        log.debug("Found {} keys matching pattern {}", keys.size(), pattern);

        if (keys.isEmpty()) {
            return completions;
        }

        // Use multiGet to efficiently retrieve all values at once
        List<String> jsonValues = redisTemplate.opsForValue().multiGet(keys);
        if (jsonValues == null) {
            return completions;
        }

        log.debug("Found {} values for keys", jsonValues.size());

        for (String jsonValue : jsonValues) {
            if (jsonValue != null) {
                try {
                    Completion completion = objectMapper.readValue(jsonValue, Completion.class);
                    if (completion != null) {
                        completions.add(completion);
                    }
                } catch (Exception e) {
                    // Skip invalid entries but don't fail the entire operation
                    log.error("Error parsing completion JSON from Redis: {}", jsonValue, e);
                    continue;
                }
            }
        }

        log.debug("deserialized {} completion records. Will limit to {}", completions.size(), limit);

        // Sort by timestamp (earliest first) and limit to the requested number
        return completions.stream()
            .sorted((a, b) -> DateFormatter.parseTimestamp(a.getTimestamp()).compareTo(
                DateFormatter.parseTimestamp(b.getTimestamp())))
            .limit(limit)
            .toList();
    }

    public void removeCompletionToken(String completionId) {
        String orderSuccessKey =
            configProperties.getApplication().getKeyStorePrefixes().getOrderSuccess() +
            ":" + completionId;
        redisTemplate.delete(orderSuccessKey);
    }
}