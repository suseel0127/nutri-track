package com.nutritrack.util;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * A small thread-safe in-memory cache.
 * - Every entry expires after a fixed time.
 * - The cache never holds more than maxEntries items (bounded memory).
 */
public class ExpiringCache<K, V> {

    private record Entry<V>(V value, long expiresAt) {
    }

    private final Map<K, Entry<V>> map = new ConcurrentHashMap<>();
    private final int maxEntries;
    private final long timeToLiveMillis;

    public ExpiringCache(int maxEntries, long timeToLiveMillis) {
        this.maxEntries = maxEntries;
        this.timeToLiveMillis = timeToLiveMillis;
    }

    public V get(K key) {
        Entry<V> entry = map.get(key);
        if (entry == null) return null;
        if (entry.expiresAt() < System.currentTimeMillis()) {
            map.remove(key, entry);
            return null;
        }
        return entry.value();
    }

    public void put(K key, V value) {
        if (map.size() >= maxEntries && !map.containsKey(key)) {
            removeExpired();
            if (map.size() >= maxEntries) removeOldest();
        }
        map.put(key, new Entry<>(value, System.currentTimeMillis() + timeToLiveMillis));
    }

    public void remove(K key) {
        map.remove(key);
    }

    public int size() {
        return map.size();
    }

    private void removeExpired() {
        long now = System.currentTimeMillis();
        map.entrySet().removeIf(e -> e.getValue().expiresAt() < now);
    }

    private void removeOldest() {
        K oldestKey = null;
        long oldestTime = Long.MAX_VALUE;
        for (Map.Entry<K, Entry<V>> e : map.entrySet()) {
            if (e.getValue().expiresAt() < oldestTime) {
                oldestTime = e.getValue().expiresAt();
                oldestKey = e.getKey();
            }
        }
        if (oldestKey != null) map.remove(oldestKey);
    }
}
