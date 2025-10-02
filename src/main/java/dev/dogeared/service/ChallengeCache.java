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

    public ChallengeCache(
        ConfigProperties configProperties,
        RedisTemplate<String, String> redisTemplate,
        ObjectMapper objectMapper
    ) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    public void storeOrder(String token, List<Integer> order) {
        try {
            // Cache expires after double the token validity time
            long cacheExpirationMs =
                configProperties.getApplication().getTokens().getChallenge().getExpiration() * 2;
            String jsonValue = objectMapper.writeValueAsString(order);
            
            redisTemplate.opsForValue().set(getKey(token), jsonValue, cacheExpirationMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store challenge order in cache", e);
        }
    }

    public List<Integer> getOrder(String token) {
        try {
            String jsonValue = redisTemplate.opsForValue().get(getKey(token));
            
            if (jsonValue == null) {
                return null;
            }
            
            return objectMapper.readValue(jsonValue, new TypeReference<List<Integer>>() {});
        } catch (Exception e) {
            throw new RuntimeException("Failed to retrieve challenge order from cache", e);
        }
    }

    public void removeEntry(String token) {
        redisTemplate.delete(getKey(token));
    }

    // For testing purposes
    public int getCacheSize() {
        Set<String> keys = redisTemplate.keys(getKey()  + ":" + "*");
        return keys != null ? keys.size() : 0;
    }

    private String getKey() {
        return getKey(null);
    }

    private String getKey(String token) {
        String challengePrefix = configProperties.getApplication().getKeyStorePrefixes().getChallenge();
        if (token == null) {
            return challengePrefix;
        } else {
            return challengePrefix + ":" + token;
        }
    }
}