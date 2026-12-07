package dev.harmonia.core.validation;

import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.type.TypeRef;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Static type information for an expression, including dynamic and invalid cases. */
public record TypeResult(
        State state,
        Optional<TypeRef> type,
        List<ValidationDiagnostic> diagnostics,
        Optional<DynamicReason> dynamicReason) {
    public enum State {
        /** The expression has a known, valid type. */
        VALID,
        /** The expression violates a known template or type contract. */
        INVALID,
        /** Available static information is insufficient to decide validity. */
        DYNAMIC
    }

    public TypeResult {
        Objects.requireNonNull(state, "state");
        Objects.requireNonNull(type, "type");
        diagnostics = List.copyOf(diagnostics);
        Objects.requireNonNull(dynamicReason, "dynamicReason");
        if (state == State.INVALID && diagnostics.isEmpty()) {
            throw new IllegalArgumentException("invalid results require diagnostics");
        }
        if (state == State.DYNAMIC && dynamicReason.isEmpty()) {
            throw new IllegalArgumentException("dynamic results require a reason");
        }
    }

    public static TypeResult valid(TypeRef type) {
        return new TypeResult(State.VALID, Optional.of(type), List.of(), Optional.empty());
    }

    public static TypeResult invalid(ValidationDiagnostic diagnostic) {
        return new TypeResult(State.INVALID, Optional.empty(), List.of(diagnostic), Optional.empty());
    }

    public static TypeResult invalid(List<ValidationDiagnostic> diagnostics, TypeRef partialType) {
        return new TypeResult(
                State.INVALID, Optional.ofNullable(partialType), diagnostics, Optional.empty());
    }

    public static TypeResult dynamic(DynamicReason reason) {
        return dynamic(reason, null);
    }

    public static TypeResult dynamic(DynamicReason reason, TypeRef partialType) {
        return new TypeResult(
                State.DYNAMIC,
                Optional.ofNullable(partialType),
                List.of(),
                Optional.of(reason));
    }
}
