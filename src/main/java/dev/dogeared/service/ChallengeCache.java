package dev.dogeared.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import dev.dogeared.config.ConfigProperties;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class ChallengeCache {
    
    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;
    private static final String CACHE_KEY_PREFIX = "challenge:";

    public ChallengeCache(ConfigProperties configProperties, RedisTemplate<String, String> redisTemplate) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
        this.objectMapper = new ObjectMapper();
    }

    public void storeOrder(String token, List<Integer> order) {
        try {
            // Cache expires after double the token validity time
            long cacheExpirationMs = configProperties.getApplication().getTokens().getChallenge().getExpiration() * 2;
            String key = CACHE_KEY_PREFIX + token;
            String jsonValue = objectMapper.writeValueAsString(order);
            
            redisTemplate.opsForValue().set(key, jsonValue, cacheExpirationMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store challenge order in cache", e);
        }
    }

    public List<Integer> getOrder(String token) {
        try {
            String key = CACHE_KEY_PREFIX + token;
            String jsonValue = redisTemplate.opsForValue().get(key);
            
            if (jsonValue == null) {
                return null;
            }
            
            return objectMapper.readValue(jsonValue, new TypeReference<List<Integer>>() {});
        } catch (Exception e) {
            throw new RuntimeException("Failed to retrieve challenge order from cache", e);
        }
    }

    public void removeEntry(String token) {
        String key = CACHE_KEY_PREFIX + token;
        redisTemplate.delete(key);
    }

    // For testing purposes
    public int getCacheSize() {
        Set<String> keys = redisTemplate.keys(CACHE_KEY_PREFIX + "*");
        return keys != null ? keys.size() : 0;
    }
}