package dev.harmonia.api.cache;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Identifies rendered component output by its template, inputs, slots, and output context. */
public record CacheKey(
        String componentIdentity,
        int registryMajor,
        int registryMinor,
        String templateDigest,
        Object effectiveParameters,
        Map<String, String> slotFingerprints,
        Object outputContext) {

    public CacheKey {
        Objects.requireNonNull(componentIdentity, "componentIdentity");
        Objects.requireNonNull(templateDigest, "templateDigest");
        Objects.requireNonNull(slotFingerprints, "slotFingerprints");
        // Map.copyOf neither preserves the caller's observable order nor permits canonical nulls.
        slotFingerprints = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(slotFingerprints));
        if (registryMajor < 0 || registryMinor < 0) {
            throw new IllegalArgumentException("registry versions must be non-negative");
        }
    }

    /** Returns the fields in the order used when encoding this key's identity. */
    public List<Object> identityParts() {
        return Collections.unmodifiableList(new ArrayList<>(Arrays.asList(
                componentIdentity,
                registryMajor,
                registryMinor,
                templateDigest,
                effectiveParameters,
                slotFingerprints,
                outputContext)));
    }
}
