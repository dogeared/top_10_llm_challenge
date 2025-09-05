package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import dev.dogeared.model.CacheEntry;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class ChallengeCache {
    
    private final ConcurrentMap<String, CacheEntry> cache = new ConcurrentHashMap<>();
    private final ConfigProperties configProperties;

    public ChallengeCache(ConfigProperties configProperties) {
        this.configProperties = configProperties;
    }

    public void storeOrder(String token, List<Integer> order) {
        // Cache expires after double the token validity time
        long cacheExpirationMs = configProperties.getApplication().getTokens().getChallenge().getExpiration() * 2;
        LocalDateTime expirationTime = LocalDateTime.now().plusNanos(cacheExpirationMs * 1_000_000);
        
        CacheEntry entry = new CacheEntry(order, expirationTime);
        cache.put(token, entry);
        
        // Clean up expired entries periodically
        cleanupExpiredEntries();
    }

    public List<Integer> getOrder(String token) {
        CacheEntry entry = cache.get(token);
        if (entry == null || entry.isExpired()) {
            if (entry != null) {
                cache.remove(token); // Remove expired entry
            }
            return null;
        }
        return entry.getOrder();
    }

    public void removeEntry(String token) {
        cache.remove(token);
    }

    private void cleanupExpiredEntries() {
        cache.entrySet().removeIf(entry -> entry.getValue().isExpired());
    }

    // For testing purposes
    public int getCacheSize() {
        cleanupExpiredEntries();
        return cache.size();
    }
}