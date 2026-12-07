package dev.harmonia.api.access;

import java.util.List;
import java.util.Objects;

/** Describes a property, callable method, or index operation exposed to templates. */
public record AccessMember(
        int id,
        String name,
        Kind kind,
        List<String> argumentTypes,
        String returnType) {

    public enum Kind {
        /** A named value that can be read from a model. */
        PROPERTY,
        /** A method explicitly exposed for template calls. */
        METHOD,
        /** An indexed access operation. */
        INDEX
    }

    public AccessMember {
        if (id < 0) {
            throw new IllegalArgumentException("id must be non-negative");
        }
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(kind, "kind");
        argumentTypes = List.copyOf(argumentTypes);
        Objects.requireNonNull(returnType, "returnType");
    }
}
