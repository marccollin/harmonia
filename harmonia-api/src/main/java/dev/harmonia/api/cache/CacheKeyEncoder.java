package dev.harmonia.api.cache;

/** Converts a cache input into a stable, cache-safe representation. */
@FunctionalInterface
public interface CacheKeyEncoder<T> {
    /** Returns the representation used when building a fragment cache key. */
    Object encode(T value);
}
