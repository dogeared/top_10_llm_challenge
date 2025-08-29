package dev.dogeared.service;

import dev.dogeared.config.TokenProperties;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class CompletionTokenService {

    private final RedisTemplate<String, String> redisTemplate;
    private final TokenProperties tokenProperties;

    public CompletionTokenService(RedisTemplate<String, String> redisTemplate, TokenProperties tokenProperties) {
        this.redisTemplate = redisTemplate;
        this.tokenProperties = tokenProperties;
    }

    public String generateUniqueCompletionId() {
        return UUID.randomUUID().toString();
    }

    public void storeCompletionToken(String jwt, String completionId) {
        // Store with configurable expiration
        long expirationMs = tokenProperties.getCompletion().getExpiration();
        redisTemplate.opsForValue().set(jwt, completionId, expirationMs, TimeUnit.MILLISECONDS);
    }

    public String getCompletionId(String jwt) {
        return redisTemplate.opsForValue().get(jwt);
    }

    public boolean isValidCompletionToken(String jwt) {
        return redisTemplate.hasKey(jwt);
    }
}