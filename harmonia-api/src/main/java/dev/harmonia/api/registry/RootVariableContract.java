package dev.harmonia.api.registry;

import java.util.Objects;

/** A root variable required or accepted by a template entry point. */
public record RootVariableContract(String name, String typeSignature, boolean required) {
    public RootVariableContract {
        name = requireText(name, "name");
        typeSignature = requireText(typeSignature, "typeSignature");
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
