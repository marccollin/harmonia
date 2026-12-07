package dev.harmonia.api.access;

import java.util.List;
import java.util.Objects;

/** Describes a model member used for template validation without requiring its runtime accessor. */
public record StaticMemberContract(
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

    public StaticMemberContract {
        name = requireText(name, "name");
        Objects.requireNonNull(kind, "kind");
        argumentTypes = List.copyOf(argumentTypes);
        for (String argumentType : argumentTypes) {
            requireText(argumentType, "argumentType");
        }
        returnType = requireText(returnType, "returnType");
        if (kind == Kind.PROPERTY && !argumentTypes.isEmpty()) {
            throw new IllegalArgumentException("properties cannot declare arguments");
        }
        if (kind == Kind.INDEX && (!name.equals("[]") || argumentTypes.size() != 1)) {
            throw new IllegalArgumentException("index members require name [] and one argument");
        }
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
