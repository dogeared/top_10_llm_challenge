package dev.dogeared.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.egifter.EGifterOrdersResponse;
import io.jsonwebtoken.Claims;
import io.jsonwebtoken.Jwts;
import io.jsonwebtoken.SignatureAlgorithm;
import io.jsonwebtoken.security.Keys;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import javax.crypto.SecretKey;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Date;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class TokenService {
    
    private final SecretKey secretKey;
    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;

    public TokenService(ConfigProperties configProperties, RedisTemplate<String, String> redisTemplate) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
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
        redisTemplate.opsForValue().set(completionId, jwt, expirationMs, TimeUnit.MILLISECONDS);
    }

    public String getCompletionToken(String completionId) {
        return redisTemplate.opsForValue().get(completionId);
    }

    public boolean isValidCompletionId(String completionId) {
        return redisTemplate.hasKey(completionId);
    }

    public boolean hasUserAlreadyWonPrize(String scmProvider, String username) {
        String key = scmProvider.toLowerCase() + ":" + username;
        return redisTemplate.hasKey(key);
    }

    public void storePrizeCompletion(
        String scmProvider, String username, String verifyUrl, String completionId,
        EGifterOrdersResponse egifterOrdersResponse
    ) {
        String key = scmProvider.toLowerCase() + ":" + username;
        
        // Create JSON object with completion details
        Map<String, Object> completionValue = new HashMap<>();
        completionValue.put("timestamp", Instant.now().toString());
        completionValue.put("verifyUrl", verifyUrl);
        completionValue.put("completionId", completionId);

        // TODO - Null checks?
        EGifterOrdersResponse.ClaimData claimData =
            egifterOrdersResponse.getLineItems().getFirst().getClaimData().getFirst();
        Map<String, String> prizeInfo = Map.of(
            "orderId", egifterOrdersResponse.getId(),
            "poNumber", egifterOrdersResponse.getPoNumber(),
            "claimId", claimData.getId(),
            "claimLink", claimData.getClaimLink(),
            "claimLinkChallengeAnswer", claimData.getClaimLinkChallengeAnswer()
        );
        completionValue.put("prizeInfo", prizeInfo);
        
        try {
            String jsonValue = new ObjectMapper().writeValueAsString(completionValue);
            // Store without expiration - prize completions are permanent records
            redisTemplate.opsForValue().set(key, jsonValue);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store prize completion record", e);
        }
    }

    public void removeCompletionToken(String completionId) {
        redisTemplate.delete(completionId);
    }
}