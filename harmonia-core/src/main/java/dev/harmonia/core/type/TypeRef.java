package dev.harmonia.core.type;

import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.stream.Collectors;

/** Structured representation of Java type signatures used during template validation. */
public sealed interface TypeRef permits TypeRef.Primitive, TypeRef.Declared, TypeRef.Array,
        TypeRef.Wildcard, TypeRef.TypeVariable, TypeRef.Null, TypeRef.Dynamic {
    String signature();

    record Primitive(String name) implements TypeRef {
        public Primitive {
            name = requireText(name, "name");
        }

        @Override
        public String signature() {
            return name;
        }
    }

    record Declared(String name, List<TypeRef> arguments) implements TypeRef {
        public Declared {
            name = requireText(name, "name");
            arguments = List.copyOf(arguments);
        }

        @Override
        public String signature() {
            return arguments.isEmpty()
                    ? name
                    : name + "<" + arguments.stream().map(TypeRef::signature).collect(Collectors.joining(",")) + ">";
        }
    }

    record Array(TypeRef component) implements TypeRef {
        public Array {
            Objects.requireNonNull(component, "component");
        }

        @Override
        public String signature() {
            return component.signature() + "[]";
        }
    }

    record Wildcard(Bound bound, Optional<TypeRef> type) implements TypeRef {
        public enum Bound {
            UNBOUNDED,
            EXTENDS,
            SUPER
        }

        public Wildcard {
            Objects.requireNonNull(bound, "bound");
            Objects.requireNonNull(type, "type");
            if ((bound == Bound.UNBOUNDED) != type.isEmpty()) {
                throw new IllegalArgumentException("unbounded wildcards cannot declare a type");
            }
        }

        @Override
        public String signature() {
            return switch (bound) {
                case UNBOUNDED -> "?";
                case EXTENDS -> "? extends " + type.orElseThrow().signature();
                case SUPER -> "? super " + type.orElseThrow().signature();
            };
        }
    }

    record TypeVariable(String name, Optional<TypeRef> upperBound) implements TypeRef {
        public TypeVariable {
            name = requireText(name, "name");
            Objects.requireNonNull(upperBound, "upperBound");
        }

        @Override
        public String signature() {
            return name;
        }
    }

    record Null() implements TypeRef {
        @Override
        public String signature() {
            return "null";
        }
    }

    record Dynamic(String reason) implements TypeRef {
        public Dynamic {
            reason = requireText(reason, "reason");
        }

        @Override
        public String signature() {
            return "<dynamic:" + reason + ">";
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
