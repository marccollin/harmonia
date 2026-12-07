package dev.harmonia.api.registry;

import java.util.Objects;

/** Declares whether a component accepts a slot and whether it supplies fallback content. */
public record SlotContract(String name, boolean required, boolean hasFallback) {
    public SlotContract {
        Objects.requireNonNull(name, "name");
        if (name.isBlank()) {
            throw new IllegalArgumentException("name must not be blank");
        }
        if (required && hasFallback) {
            throw new IllegalArgumentException("a slot with fallback content cannot be required");
        }
    }
}
