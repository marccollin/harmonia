package dev.harmonia.core.type;

import dev.harmonia.api.access.AccessMember;
import dev.harmonia.api.access.StaticTypeRegistry;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;

/** Selects compatible callable overloads for statically or dynamically typed arguments. */
public final class CallableResolver {
    private final TypeSystem types;

    public CallableResolver(TypeSystem types) {
        this.types = types;
    }

    public Resolution resolve(
            List<TypeSystem.ResolvedMember> candidates, List<TypeRef> argumentTypes) {
        List<ScoredCandidate> compatible = new ArrayList<>();
        for (TypeSystem.ResolvedMember candidate : candidates) {
            if (candidate.argumentTypes().size() != argumentTypes.size()) {
                continue;
            }
            int score = score(types, candidate.argumentTypes(), argumentTypes);
            if (score != Integer.MAX_VALUE) {
                compatible.add(new ScoredCandidate(candidate, score));
            }
        }
        compatible.sort(Comparator.comparingInt(ScoredCandidate::score));
        if (compatible.isEmpty()) {
            return new Resolution(Status.NONE, Optional.empty());
        }
        if (compatible.size() > 1 && compatible.get(0).score() == compatible.get(1).score()) {
            return new Resolution(Status.AMBIGUOUS, Optional.empty());
        }
        return new Resolution(Status.FOUND, Optional.of(compatible.get(0).candidate()));
    }

    public static RuntimeResolution resolveRuntime(
            List<AccessMember> members, String name, Object[] arguments) {
        TypeSystem types = new TypeSystem(StaticTypeRegistry.empty());
        TypeSignatureParser parser = new TypeSignatureParser();
        List<TypeRef> argumentTypes = new ArrayList<>(arguments.length);
        for (Object argument : arguments) {
            argumentTypes.add(runtimeType(argument));
        }
        List<RuntimeCandidate> compatible = new ArrayList<>();
        for (AccessMember member : members) {
            if (member.kind() != AccessMember.Kind.METHOD
                    || !member.name().equals(name)
                    || member.argumentTypes().size() != arguments.length) {
                continue;
            }
            List<TypeRef> expected = member.argumentTypes().stream().map(parser::parse).toList();
            int score = score(types, expected, argumentTypes);
            if (score != Integer.MAX_VALUE) {
                compatible.add(new RuntimeCandidate(member, score));
            }
        }
        compatible.sort(Comparator.comparingInt(RuntimeCandidate::score));
        if (compatible.isEmpty()) {
            return new RuntimeResolution(Status.NONE, Optional.empty());
        }
        if (compatible.size() > 1 && compatible.get(0).score() == compatible.get(1).score()) {
            return new RuntimeResolution(Status.AMBIGUOUS, Optional.empty());
        }
        return new RuntimeResolution(Status.FOUND, Optional.of(compatible.get(0).member()));
    }

    public static Object[] coerceArguments(AccessMember member, Object[] arguments) {
        Object[] converted = arguments.clone();
        for (int index = 0; index < converted.length; index++) {
            converted[index] = coerce(converted[index], member.argumentTypes().get(index));
        }
        return converted;
    }

    private static Object coerce(Object value, String signature) {
        if (!(value instanceof Number number)) {
            return value;
        }
        return switch (signature) {
            case "byte", "java.lang.Byte" -> number.byteValue();
            case "short", "java.lang.Short" -> number.shortValue();
            case "int", "java.lang.Integer" -> number.intValue();
            case "long", "java.lang.Long" -> number.longValue();
            case "float", "java.lang.Float" -> number.floatValue();
            case "double", "java.lang.Double" -> number.doubleValue();
            case "java.math.BigInteger" -> value instanceof java.math.BigDecimal decimal
                    ? decimal.toBigInteger()
                    : java.math.BigInteger.valueOf(number.longValue());
            case "java.math.BigDecimal" -> value instanceof java.math.BigDecimal
                    ? value
                    : new java.math.BigDecimal(number.toString());
            default -> value;
        };
    }

    private static int score(
            TypeSystem types, List<TypeRef> expectedTypes, List<TypeRef> actualTypes) {
        int score = 0;
        for (int index = 0; index < actualTypes.size(); index++) {
            int argumentScore =
                    types.compatibilityScore(expectedTypes.get(index), actualTypes.get(index));
            if (argumentScore == Integer.MAX_VALUE) {
                return Integer.MAX_VALUE;
            }
            score += argumentScore;
        }
        return score;
    }

    private static TypeRef runtimeType(Object value) {
        if (value == null) return TypeSystem.NULL;
        if (value instanceof Byte) return new TypeRef.Declared("java.lang.Byte", List.of());
        if (value instanceof Short) return new TypeRef.Declared("java.lang.Short", List.of());
        if (value instanceof Integer) return new TypeRef.Declared("java.lang.Integer", List.of());
        if (value instanceof Long) return new TypeRef.Declared("java.lang.Long", List.of());
        if (value instanceof Float) return new TypeRef.Declared("java.lang.Float", List.of());
        if (value instanceof Double) return new TypeRef.Declared("java.lang.Double", List.of());
        if (value instanceof java.math.BigDecimal) return TypeSystem.BIG_DECIMAL;
        if (value instanceof CharSequence) return TypeSystem.STRING;
        if (value instanceof Boolean) return new TypeRef.Declared("java.lang.Boolean", List.of());
        return new TypeRef.Declared(value.getClass().getName(), List.of());
    }

    public enum Status {
        FOUND,
        NONE,
        AMBIGUOUS
    }

    public record Resolution(Status status, Optional<TypeSystem.ResolvedMember> member) {
    }

    public record RuntimeResolution(Status status, Optional<AccessMember> member) {
    }

    private record ScoredCandidate(TypeSystem.ResolvedMember candidate, int score) {
    }

    private record RuntimeCandidate(AccessMember member, int score) {
    }
}
