package dev.harmonia.api.cache;

import java.util.Optional;

/** Stores completed component output for reuse across render requests. */
public interface FragmentCache {
    /** Returns cached output for {@code key}, if present. */
    Optional<String> get(CacheKey key);

    /** Stores fully rendered output under {@code key}. */
    void put(CacheKey key, String completedOutput);

    /** Removes the entry for {@code key}. */
    void invalidate(CacheKey key);

    /** Removes all entries and resets implementation-defined cache state. */
    void clear();

    /** Returns the cache's current counters and approximate size. */
    CacheStatistics statistics();
}
