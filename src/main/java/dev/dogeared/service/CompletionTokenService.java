package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.UUID;
import java.util.concurrent.TimeUnit;

@Service
public class CompletionTokenService {

    private final RedisTemplate<String, String> redisTemplate;
    private final ConfigProperties configProperties;

    public CompletionTokenService(RedisTemplate<String, String> redisTemplate, ConfigProperties configProperties) {
        this.redisTemplate = redisTemplate;
        this.configProperties = configProperties;
    }

    public String generateUniqueCompletionId() {
        return UUID.randomUUID().toString();
    }

    public void storeCompletionToken(String jwt, String completionId) {
        // Store with configurable expiration
        long expirationMs = configProperties.getTokens().getCompletion().getExpiration();
        redisTemplate.opsForValue().set(jwt, completionId, expirationMs, TimeUnit.MILLISECONDS);
    }

    public String getCompletionId(String jwt) {
        return redisTemplate.opsForValue().get(jwt);
    }

    public boolean isValidCompletionToken(String jwt) {
        return redisTemplate.hasKey(jwt);
    }
}