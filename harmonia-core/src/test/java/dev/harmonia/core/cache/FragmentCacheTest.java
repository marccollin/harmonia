package dev.harmonia.core.cache;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.cache.CacheKey;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class FragmentCacheTest {
    @Test
    void encodes_nulls_and_preserves_ordered_values_without_source_position() {
        CanonicalValueEncoder encoder = new CanonicalValueEncoder();
        assertTrue(encoder.encode(List.of("value", 2, true)).isPresent());
        assertTrue(encoder.encode(null).isPresent());
        assertFalse(encoder.encode(new Object()).isPresent());

        Map<String, String> slots = new LinkedHashMap<>();
        slots.put("body", "digest");
        CacheKey first = new CacheKey("module:card", 1, 0, "template", List.of("x"), slots, null);
        CacheKey equivalent = new CacheKey("module:card", 1, 0, "template", List.of("x"), slots, null);
        DefaultFragmentCache cache = new DefaultFragmentCache(1, 1_024);
        cache.put(first, "<p>x</p>");
        assertEquals("<p>x</p>", cache.get(equivalent).orElseThrow());
    }

    @Test
    void rejects_cyclic_and_oversized_values_and_evicts_at_its_bound() {
        List<Object> cycle = new java.util.ArrayList<>();
        cycle.add(cycle);
        assertFalse(new CanonicalValueEncoder().encode(cycle).isPresent());
        assertFalse(new CanonicalValueEncoder(2, 20).encode(List.of("more than twenty characters")).isPresent());

        DefaultFragmentCache cache = new DefaultFragmentCache(1, 1_024);
        CacheKey first = new CacheKey("one", 1, 0, "d", null, Map.of(), null);
        CacheKey second = new CacheKey("two", 1, 0, "d", null, Map.of(), null);
        cache.put(first, "one");
        cache.put(second, "two");
        assertFalse(cache.get(first).isPresent());
        assertEquals("two", cache.get(second).orElseThrow());
    }
}
