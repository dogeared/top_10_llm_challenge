package dev.dogeared.service;

import tools.jackson.core.JacksonException;
import tools.jackson.core.type.TypeReference;
import tools.jackson.databind.ObjectMapper;
import org.springframework.data.redis.core.Cursor;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ScanOptions;
import org.springframework.stereotype.Service;

import java.util.LinkedHashSet;
import java.util.Set;
import java.util.concurrent.TimeUnit;

@Service
public class RedisJsonService {

    private final RedisTemplate<String, String> redisTemplate;
    private final ObjectMapper objectMapper;

    public RedisJsonService(RedisTemplate<String, String> redisTemplate, ObjectMapper objectMapper) {
        this.redisTemplate = redisTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Get a value from Redis and deserialize it to the specified type
     */
    public <T> T get(String key, Class<T> type) {
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, type);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to deserialize JSON from Redis for key: " + key, e);
        }
    }

    /**
     * Get a value from Redis and deserialize it using TypeReference (for generic types like List<Integer>)
     */
    public <T> T get(String key, TypeReference<T> typeReference) {
        String json = redisTemplate.opsForValue().get(key);
        if (json == null) {
            return null;
        }
        try {
            return objectMapper.readValue(json, typeReference);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to deserialize JSON from Redis for key: " + key, e);
        }
    }

    /**
     * Serialize an object to JSON and store it in Redis
     */
    public <T> void set(String key, T value) {
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to serialize object to JSON for key: " + key, e);
        }
    }

    /**
     * Serialize an object to JSON and store it in Redis with expiration
     */
    public <T> void set(String key, T value, long timeout, TimeUnit unit) {
        try {
            String json = objectMapper.writeValueAsString(value);
            redisTemplate.opsForValue().set(key, json, timeout, unit);
        } catch (JacksonException e) {
            throw new RuntimeException("Failed to serialize object to JSON for key: " + key, e);
        }
    }

    /**
     * Check if a key exists in Redis
     */
    public boolean hasKey(String key) {
        return Boolean.TRUE.equals(redisTemplate.hasKey(key));
    }

    /**
     * Return all keys matching a glob pattern, using non-blocking SCAN (never the
     * blocking KEYS command) so this is safe to call on a live server.
     */
    public Set<String> keys(String pattern) {
        Set<String> keys = new LinkedHashSet<>();
        ScanOptions options = ScanOptions.scanOptions().match(pattern).count(100).build();
        try (Cursor<String> cursor = redisTemplate.scan(options)) {
            cursor.forEachRemaining(keys::add);
        }
        return keys;
    }

    /**
     * Delete a key from Redis
     */
    public void delete(String key) {
        redisTemplate.delete(key);
    }
}
