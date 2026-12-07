package dev.harmonia.api.registry;

import java.util.Objects;
import java.util.Optional;

/** Declared type, requiredness, and default-value rules for a component parameter. */
public record ParameterContract(
        String name,
        String typeSignature,
        boolean required,
        DefaultKind defaultKind,
        Optional<String> defaultValue,
        Optional<String> accessorType) {

    public enum DefaultKind {
        /** No default is declared. */
        NONE,
        /** The default is a literal value. */
        LITERAL,
        /** The default is explicitly null. */
        NULL
    }

    public ParameterContract {
        name = requireName(name, "name");
        typeSignature = requireName(typeSignature, "typeSignature");
        Objects.requireNonNull(defaultKind, "defaultKind");
        Objects.requireNonNull(defaultValue, "defaultValue");
        Objects.requireNonNull(accessorType, "accessorType");
        if (required && defaultKind != DefaultKind.NONE) {
            throw new IllegalArgumentException("required parameters cannot declare defaults");
        }
        if ((defaultKind == DefaultKind.LITERAL) != defaultValue.isPresent()) {
            throw new IllegalArgumentException("literal defaults require exactly one default value");
        }
    }

    private static String requireName(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }
}
