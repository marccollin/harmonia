package dev.harmonia.api.cache;

/** A point-in-time snapshot of fragment-cache activity and size. */
public record CacheStatistics(long hits, long misses, long entries, long approximateBytes) {
    public CacheStatistics {
        if (hits < 0 || misses < 0 || entries < 0 || approximateBytes < 0) {
            throw new IllegalArgumentException("cache statistics must be non-negative");
        }
    }
}
