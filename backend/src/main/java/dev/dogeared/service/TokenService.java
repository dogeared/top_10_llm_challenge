package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.ClaimRecord;
import dev.dogeared.model.Completion;
import dev.dogeared.model.KeyStorePrefix;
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
import java.util.stream.IntStream;

@Service
public class TokenService {

    private final SecretKey secretKey;
    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;
    private final RedisJsonService redisJsonService;

    private final Logger log = LoggerFactory.getLogger(TokenService.class);

    public TokenService(
        ConfigProperties configProperties,
        RedisTemplate<String, String> redisTemplate,
        RedisJsonService redisJsonService
    ) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
        this.redisJsonService = redisJsonService;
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

    public String generateCompletionToken(String completionId, Date expirationDate) {
        if (expirationDate == null) {
            throw new IllegalArgumentException("Expiration date cannot be null");
        }

        Date now = new Date();

        return Jwts.builder()
                .claim("completionId", completionId)
                .issuedAt(now)
                .expiration(expirationDate)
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
            // Without this, the caller — usually Top10Controller.validateCompletionToken —
            // raises a generic "Invalid or expired completion token" with no signal about
            // whether the cause was a bad signature, malformed JWT, expiration, or
            // something else. Logging the underlying exception class + message is the
            // minimum needed to triage.
            log.warn("isTokenValid rejected a token: {}: {}", e.getClass().getSimpleName(), e.getMessage());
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
            log.warn("getCompletionIdFromToken failed: {}: {}", e.getClass().getSimpleName(), e.getMessage());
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
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        redisTemplate.opsForValue().set(orderSuccessKey, jwt, expirationMs, TimeUnit.MILLISECONDS);
    }

    public String getCompletionToken(String completionId) {
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        return redisTemplate.opsForValue().get(orderSuccessKey);
    }

    public boolean isValidCompletionId(String completionId) {
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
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
            // Store without expiration - prize completions are permanent records
            redisJsonService.set(key, completion);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store prize completion record", e);
        }
    }

    public List<ClaimRecord> getClaimsByPattern(String pattern, int limit) {
        List<ClaimRecord> claimRecords = new ArrayList<>();
        List<String> keys = new ArrayList<>();

        // Use ScanOptions to match the pattern and iterate over the cursor
        // Retrieve ALL keys first to ensure we can sort and get the earliest entries
        try (Cursor<String> cursor = redisTemplate.scan(ScanOptions.scanOptions().match(pattern).build())) {
            while (cursor.hasNext()) {
                keys.add(cursor.next());
            }
        }

        log.debug("Found {} keys matching pattern {}", keys.size(), pattern);

        if (keys.isEmpty()) {
            return claimRecords;
        }

        // Retrieve and deserialize each completion
        for (String key : keys) {
            try {
                ClaimRecord claim = redisJsonService.get(key, ClaimRecord.class);
                if (claim != null) {
                    claimRecords.add(claim);
                }
            } catch (Exception e) {
                // Skip invalid entries but don't fail the entire operation
                log.error("Error parsing completion JSON from Redis for key: {}", key, e);
            }
        }

        log.debug("Deserialized {} completion records. Will sort and limit to {}", claimRecords.size(), limit);

        // Sort by timestamp (earliest first) and then limit to the requested number
        // This ensures we get the truly earliest N entries, not just N random entries
        return claimRecords.stream()
                .sorted((a, b) -> DateFormatter.parseTimestamp(a.getTimestamp()).compareTo(
                        DateFormatter.parseTimestamp(b.getTimestamp())))
                .limit(limit)
                .toList();
    }

    public void removeCompletionToken(String completionId) {
        String orderSuccessKey = KeyStorePrefix.ORDERED + ":" + completionId;
        redisTemplate.delete(orderSuccessKey);
    }

    // Claim token methods
    public String generateClaimToken(String claimId, Date expirationDate) {
        if (expirationDate == null) {
            throw new IllegalArgumentException("Expiration date cannot be null");
        }

        Date now = new Date();

        return Jwts.builder()
                .claim("claimId", claimId)
                .issuedAt(now)
                .expiration(expirationDate)
                .signWith(secretKey)
                .compact();
    }

    public String generateUniqueClaimId() {
        return UUID.randomUUID().toString();
    }
}