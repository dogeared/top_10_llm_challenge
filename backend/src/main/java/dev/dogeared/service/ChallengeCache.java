package dev.dogeared.service;

import com.fasterxml.jackson.core.type.TypeReference;
import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.KeyStorePrefix;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class ChallengeCache {

    private final ConfigProperties configProperties;
    private final RedisTemplate<String, String> redisTemplate;
    private final RedisJsonService redisJsonService;

    public ChallengeCache(
        ConfigProperties configProperties,
        RedisTemplate<String, String> redisTemplate,
        RedisJsonService redisJsonService
    ) {
        this.configProperties = configProperties;
        this.redisTemplate = redisTemplate;
        this.redisJsonService = redisJsonService;
    }

    public void storeOrder(String token, List<Integer> order) {
        try {
            // Cache expires after double the token validity time
            long cacheExpirationMs =
                configProperties.getApplication().getTokens().getChallenge().getExpiration() * 2;

            redisJsonService.set(getKey(token), order, cacheExpirationMs, TimeUnit.MILLISECONDS);
        } catch (Exception e) {
            throw new RuntimeException("Failed to store challenge order in cache", e);
        }
    }

    public List<Integer> getOrder(String token) {
        try {
            return redisJsonService.get(getKey(token), new TypeReference<List<Integer>>() {});
        } catch (Exception e) {
            throw new RuntimeException("Failed to retrieve challenge order from cache", e);
        }
    }

    public void removeEntry(String token) {
        redisJsonService.delete(getKey(token));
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
        String challengePrefix = KeyStorePrefix.CHALLENGE.toString();
        if (token == null) {
            return challengePrefix;
        } else {
            return challengePrefix + ":" + token;
        }
    }
}