package dev.harmonia.core.cache;

import dev.harmonia.api.cache.CacheKey;
import dev.harmonia.api.cache.CacheStatistics;
import dev.harmonia.api.cache.FragmentCache;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** A bounded in-memory cache. Entries are installed only after a complete String is available. */
public final class DefaultFragmentCache implements FragmentCache {
    private final int maximumEntries;
    private final long maximumBytes;
    private final CanonicalValueEncoder encoder;
    private final LinkedHashMap<String, String> entries = new LinkedHashMap<>(16, 0.75F, true);
    private long hits;
    private long misses;
    private long bytes;

    public DefaultFragmentCache(int maximumEntries, long maximumBytes) {
        this(maximumEntries, maximumBytes, new CanonicalValueEncoder());
    }

    public DefaultFragmentCache(int maximumEntries, long maximumBytes, CanonicalValueEncoder encoder) {
        if (maximumEntries < 1 || maximumBytes < 1) throw new IllegalArgumentException("cache bounds must be positive");
        this.maximumEntries = maximumEntries;
        this.maximumBytes = maximumBytes;
        this.encoder = Objects.requireNonNull(encoder, "encoder");
    }

    @Override
    public synchronized Optional<String> get(CacheKey key) {
        String encoded = key(key);
        if (encoded == null) {
            misses++;
            return Optional.empty();
        }
        String result = entries.get(encoded);
        if (result == null) {
            misses++;
            return Optional.empty();
        }
        hits++;
        return Optional.of(result);
    }

    @Override
    public synchronized void put(CacheKey key, String completedOutput) {
        Objects.requireNonNull(completedOutput, "completedOutput");
        String encoded = key(key);
        if (encoded == null) return;
        long size = size(encoded, completedOutput);
        if (size > maximumBytes) return;
        String prior = entries.put(encoded, completedOutput);
        if (prior != null) bytes -= size(encoded, prior);
        bytes += size;
        while (entries.size() > maximumEntries || bytes > maximumBytes) {
            Map.Entry<String, String> eldest = entries.entrySet().iterator().next();
            bytes -= size(eldest.getKey(), eldest.getValue());
            entries.remove(eldest.getKey());
        }
    }

    @Override
    public synchronized void invalidate(CacheKey key) {
        String encoded = key(key);
        if (encoded != null) {
            String removed = entries.remove(encoded);
            if (removed != null) bytes -= size(encoded, removed);
        }
    }

    @Override
    public synchronized void clear() {
        entries.clear();
        bytes = 0;
    }

    @Override
    public synchronized CacheStatistics statistics() {
        return new CacheStatistics(hits, misses, entries.size(), bytes);
    }

    private String key(CacheKey key) {
        return encoder.encode(Objects.requireNonNull(key, "key").identityParts()).orElse(null);
    }

    private static long size(String key, String value) {
        return key.getBytes(StandardCharsets.UTF_8).length + value.getBytes(StandardCharsets.UTF_8).length;
    }
}
