package dev.dogeared.service;

import dev.dogeared.config.ConfigProperties;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import io.github.bucket4j.Refill;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

@Service
public class RateLimitingService {

    private final ConcurrentMap<String, Bucket> buckets = new ConcurrentHashMap<>();
    private final ConfigProperties configProperties;

    public RateLimitingService(ConfigProperties configProperties) {
        this.configProperties = configProperties;
    }

    public Bucket createNewBucket() {
        Bandwidth limit = Bandwidth.classic(
            configProperties.getRateLimiting().getBurstCapacity(),
            Refill.intervally(configProperties.getRateLimiting().getRequestsPerMinute(), Duration.ofMinutes(1))
        );
        return Bucket.builder()
                .addLimit(limit)
                .build();
    }

    public Bucket resolveBucket(String key) {
        return buckets.computeIfAbsent(key, k -> createNewBucket());
    }

    public boolean isAllowed(String key) {
        Bucket bucket = resolveBucket(key);
        return bucket.tryConsume(1);
    }

    public void clearBuckets() {
        buckets.clear();
    }
}