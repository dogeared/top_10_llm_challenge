package dev.dogeared.model;

import java.time.LocalDateTime;
import java.util.List;

public class CacheEntry {
    private List<Integer> order;
    private LocalDateTime expirationTime;

    public CacheEntry() {}

    public CacheEntry(List<Integer> order, LocalDateTime expirationTime) {
        this.order = order;
        this.expirationTime = expirationTime;
    }

    public List<Integer> getOrder() {
        return order;
    }

    public void setOrder(List<Integer> order) {
        this.order = order;
    }

    public LocalDateTime getExpirationTime() {
        return expirationTime;
    }

    public void setExpirationTime(LocalDateTime expirationTime) {
        this.expirationTime = expirationTime;
    }

    public boolean isExpired() {
        return LocalDateTime.now().isAfter(expirationTime);
    }
}