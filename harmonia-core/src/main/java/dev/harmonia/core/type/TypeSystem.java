package dev.harmonia.core.type;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.core.validation.DynamicReason;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

/** Resolves static members and checks type compatibility for template expressions. */
public final class TypeSystem {
    public static final TypeRef.Primitive BOOLEAN = new TypeRef.Primitive("boolean");
    public static final TypeRef.Primitive INT = new TypeRef.Primitive("int");
    public static final TypeRef.Declared STRING = new TypeRef.Declared("java.lang.String", List.of());
    public static final TypeRef.Declared BIG_DECIMAL =
            new TypeRef.Declared("java.math.BigDecimal", List.of());
    public static final TypeRef.Declared OBJECT =
            new TypeRef.Declared("java.lang.Object", List.of());
    private static final String MAP_ENTRY = "java.util.Map.Entry";
    public static final TypeRef.Declared ITERATION_STATE =
            new TypeRef.Declared("dev.harmonia.core.render.RenderFrame.IterationState", List.of());
    public static final TypeRef.Null NULL = new TypeRef.Null();

    private static final Set<String> COLLECTIONS = Set.of(
            "java.util.Collection",
            "java.util.List",
            "java.util.Set",
            "java.lang.Iterable",
            "java.util.ArrayList",
            "java.util.LinkedList");
    private static final Set<String> LISTS =
            Set.of("java.util.List", "java.util.ArrayList", "java.util.LinkedList");
    private static final Set<String> MAPS =
            Set.of("java.util.Map", "java.util.HashMap", "java.util.LinkedHashMap");
    private static final Set<String> CHARACTER_SEQUENCES = Set.of(
            "java.lang.String",
            "String",
            "java.lang.CharSequence",
            "java.lang.StringBuilder",
            "java.lang.StringBuffer");
    private static final Set<String> NUMERIC = Set.of(
            "byte",
            "short",
            "int",
            "long",
            "float",
            "double",
            "java.lang.Byte",
            "java.lang.Short",
            "java.lang.Integer",
            "java.lang.Long",
            "java.lang.Float",
            "java.lang.Double",
            "java.math.BigDecimal",
            "java.math.BigInteger");
    private static final Map<String, String> BOXED = Map.of(
            "boolean", "java.lang.Boolean",
            "byte", "java.lang.Byte",
            "short", "java.lang.Short",
            "int", "java.lang.Integer",
            "long", "java.lang.Long",
            "float", "java.lang.Float",
            "double", "java.lang.Double",
            "char", "java.lang.Character");

    private final TypeSignatureParser parser;
    private final Map<String, ContractBinding> contracts;

    public TypeSystem(StaticTypeRegistry registry) {
        this(registry, new TypeSignatureParser());
    }

    public TypeSystem(StaticTypeRegistry registry, TypeSignatureParser parser) {
        this.parser = parser;
        Map<String, ContractBinding> indexed = new LinkedHashMap<>();
        for (StaticTypeContract contract : registry.types()) {
            TypeRef parsed = parser.parse(contract.typeSignature());
            if (!(parsed instanceof TypeRef.Declared declared)) {
                throw new IllegalArgumentException(
                        "static type contract must be declared: " + contract.typeSignature());
            }
            ContractBinding previous =
                    indexed.putIfAbsent(declared.name(), new ContractBinding(declared, typeParameters(declared), contract));
            if (previous != null && !previous.contract().equals(contract)) {
                throw new IllegalArgumentException("conflicting static type contract for " + declared.name());
            }
        }
        contracts = Map.copyOf(indexed);
    }

    public TypeRef parse(String signature) {
        return parser.parse(signature);
    }

    public Optional<DynamicReason> dynamicReason(TypeRef type) {
        if (type instanceof TypeRef.Dynamic) {
            return Optional.of(DynamicReason.DYNAMIC_INPUT);
        }
        if (type instanceof TypeRef.TypeVariable variable) {
            return variable.upperBound().isPresent()
                    ? dynamicReason(variable.upperBound().orElseThrow())
                    : Optional.of(DynamicReason.TYPE_VARIABLE);
        }
        if (type instanceof TypeRef.Wildcard wildcard) {
            return wildcard.bound() == TypeRef.Wildcard.Bound.EXTENDS
                    ? dynamicReason(wildcard.type().orElseThrow())
                    : Optional.of(DynamicReason.UNBOUNDED_WILDCARD);
        }
        if (type instanceof TypeRef.Declared declared) {
            if (isObject(declared)) {
                return Optional.of(DynamicReason.OBJECT_TYPE);
            }
            if (COLLECTIONS.contains(declared.name()) && declared.arguments().isEmpty()) {
                return Optional.of(DynamicReason.RAW_COLLECTION);
            }
            if (MAPS.contains(declared.name()) && declared.arguments().isEmpty()) {
                return Optional.of(DynamicReason.RAW_MAP);
            }
        }
        return Optional.empty();
    }

    public Optional<TypeRef> property(TypeRef target, String name) {
        TypeRef readable = readable(target);
        if (readable instanceof TypeRef.Declared declared) {
            if (isMap(declared)) {
                if (declared.arguments().size() != 2) {
                    return Optional.empty();
                }
                TypeRef key = readable(declared.arguments().get(0));
                return isAssignable(key, STRING)
                        ? Optional.of(readable(declared.arguments().get(1)))
                        : Optional.empty();
            }
            if (isCharacterSequence(declared) && name.equals("length")) {
                return Optional.of(INT);
            }
            if (declared.name().equals(MAP_ENTRY)) {
                if (declared.arguments().size() != 2) {
                    return Optional.empty();
                }
                return switch (name) {
                    case "key" -> Optional.of(readable(declared.arguments().get(0)));
                    case "value" -> Optional.of(readable(declared.arguments().get(1)));
                    default -> Optional.empty();
                };
            }
            if (declared.name().equals(ITERATION_STATE.name())) {
                return switch (name) {
                    case "index", "count" -> Optional.of(INT);
                    case "first", "last", "odd", "even" -> Optional.of(BOOLEAN);
                    default -> Optional.empty();
                };
            }
            return members(declared, StaticMemberContract.Kind.PROPERTY, name).stream()
                    .findFirst()
                    .map(ResolvedMember::returnType);
        }
        return Optional.empty();
    }

    public List<ResolvedMember> methods(TypeRef target, String name) {
        TypeRef readable = readable(target);
        if (readable instanceof TypeRef.Declared declared) {
            return members(declared, StaticMemberContract.Kind.METHOD, name);
        }
        return List.of();
    }

    public List<ResolvedMember> indexes(TypeRef target) {
        TypeRef readable = readable(target);
        if (readable instanceof TypeRef.Declared declared) {
            return members(declared, StaticMemberContract.Kind.INDEX, "[]");
        }
        return List.of();
    }

    /** The type of {@code values()} on a map, or empty when {@code target} is not a fully typed map. */
    public Optional<TypeRef> mapValues(TypeRef target) {
        return readable(target) instanceof TypeRef.Declared declared
                        && isMap(declared)
                        && declared.arguments().size() == 2
                ? Optional.of(new TypeRef.Declared("java.util.Collection", List.of(declared.arguments().get(1))))
                : Optional.empty();
    }

    /** Whether {@code element} can be passed to {@code contains} on a collection; true for raw collections. */
    public boolean collectionAccepts(TypeRef target, TypeRef element) {
        return readable(target) instanceof TypeRef.Declared declared
                && isCollection(declared)
                && (declared.arguments().size() != 1 || isAssignable(declared.arguments().get(0), element));
    }

    /** The type of {@code keySet()} on a map, or empty when {@code target} is not a fully typed map. */
    public Optional<TypeRef> mapKeys(TypeRef target) {
        return readable(target) instanceof TypeRef.Declared declared
                        && isMap(declared)
                        && declared.arguments().size() == 2
                ? Optional.of(new TypeRef.Declared("java.util.Set", List.of(declared.arguments().get(0))))
                : Optional.empty();
    }

    /** The type of {@code get(key)} on a map, or empty when {@code target} is not a fully typed map. */
    public Optional<TypeRef> mapValueType(TypeRef target) {
        return readable(target) instanceof TypeRef.Declared declared
                        && isMap(declared)
                        && declared.arguments().size() == 2
                ? Optional.of(declared.arguments().get(1))
                : Optional.empty();
    }

    /** Whether {@code key} can be passed to {@code containsKey} on a map; true for raw maps. */
    public boolean mapKeyAccepts(TypeRef target, TypeRef key) {
        return readable(target) instanceof TypeRef.Declared declared
                && isMap(declared)
                //Map<K, V> : arguments().get(0) = K, type of key
                && (declared.arguments().size() != 2 || isAssignable(declared.arguments().get(0), key));
    }

    /** Whether {@code value} can be passed to {@code containsValue} on a map; true for raw maps. */
    public boolean mapValueAccepts(TypeRef target, TypeRef value) {
        return readable(target) instanceof TypeRef.Declared declared
                && isMap(declared)
                //Map<K, V> : arguments().get(1) = V, type of value
                && (declared.arguments().size() != 2 || isAssignable(declared.arguments().get(1), value));
    }

    public Optional<TypeRef> indexedElement(TypeRef target) {
        TypeRef readable = readable(target);
        if (readable instanceof TypeRef.Array array) {
            return Optional.of(readable(array.component()));
        }
        if (readable instanceof TypeRef.Declared declared) {
            if (isList(declared)) {
                return declared.arguments().size() == 1
                        ? Optional.of(readable(declared.arguments().get(0)))
                        : Optional.empty();
            }
            if (isCharacterSequence(declared)) {
                return Optional.of(STRING);
            }
            if (isMap(declared)) {
                return declared.arguments().size() == 2
                        ? Optional.of(readable(declared.arguments().get(1)))
                        : Optional.empty();
            }
        }
        return Optional.empty();
    }

    public Optional<TypeRef> iterationElement(TypeRef target) {
        TypeRef readable = readable(target);
        if (readable instanceof TypeRef.Array array) {
            return Optional.of(readable(array.component()));
        }
        if (readable instanceof TypeRef.Declared declared) {
            if (isCollection(declared)) {
                return declared.arguments().size() == 1
                        ? Optional.of(readable(declared.arguments().get(0)))
                        : Optional.empty();
            }
            if (isCharacterSequence(declared)) {
                return Optional.of(STRING);
            }
            if (isMap(declared)) {
                return declared.arguments().size() == 2
                        ? Optional.of(new TypeRef.Declared(MAP_ENTRY, declared.arguments()))
                        : Optional.empty();
            }
        }
        return Optional.of(readable);
    }

    public boolean numeric(TypeRef type) {
        return NUMERIC.contains(boxedName(readable(type)));
    }

    public boolean characterSequence(TypeRef type) {
        return readable(type) instanceof TypeRef.Declared declared && isCharacterSequence(declared);
    }

    public boolean collection(TypeRef type) {
        return readable(type) instanceof TypeRef.Declared declared && isCollection(declared);
    }

    public boolean map(TypeRef type) {
        return readable(type) instanceof TypeRef.Declared declared && isMap(declared);
    }

    public boolean list(TypeRef type) {
        return readable(type) instanceof TypeRef.Declared declared && isList(declared);
    }

    public boolean isAssignable(TypeRef expected, TypeRef actual) {
        expected = readable(expected);
        actual = readable(actual);
        if (expected instanceof TypeRef.Dynamic || actual instanceof TypeRef.Dynamic) {
            return true;
        }
        if (actual instanceof TypeRef.Null) {
            return !(expected instanceof TypeRef.Primitive);
        }
        if (expected.equals(actual) || boxedName(expected).equals(boxedName(actual))) {
            return true;
        }
        if (expected instanceof TypeRef.Declared declaredExpected && isObject(declaredExpected)) {
            return true;
        }
        if (numeric(expected) && numeric(actual)) {
            return true;
        }
        if (expected instanceof TypeRef.Array expectedArray && actual instanceof TypeRef.Array actualArray) {
            return isAssignable(expectedArray.component(), actualArray.component());
        }
        if (expected instanceof TypeRef.Wildcard wildcard) {
            return switch (wildcard.bound()) {
                case UNBOUNDED -> true;
                case EXTENDS -> isAssignable(wildcard.type().orElseThrow(), actual);
                case SUPER -> isAssignable(actual, wildcard.type().orElseThrow());
            };
        }
        if (expected instanceof TypeRef.Declared expectedDeclared
                && actual instanceof TypeRef.Declared actualDeclared) {
            if (expectedDeclared.name().equals("java.lang.CharSequence")
                    && isCharacterSequence(actualDeclared)) {
                return true;
            }
            if ((expectedDeclared.name().equals("java.io.Serializable")
                            || expectedDeclared.name().equals("java.lang.Comparable"))
                    && actualDeclared.name().equals("java.lang.String")) {
                return true;
            }
            if (!expectedDeclared.name().equals(actualDeclared.name())) {
                return false;
            }
            if (expectedDeclared.arguments().isEmpty() || actualDeclared.arguments().isEmpty()) {
                return true;
            }
            if (expectedDeclared.arguments().size() != actualDeclared.arguments().size()) {
                return false;
            }
            for (int index = 0; index < expectedDeclared.arguments().size(); index++) {
                if (!isAssignable(
                        expectedDeclared.arguments().get(index),
                        actualDeclared.arguments().get(index))) {
                    return false;
                }
            }
            return true;
        }
        return false;
    }

    public int compatibilityScore(TypeRef expected, TypeRef actual) {
        if (!isAssignable(expected, actual)) {
            return Integer.MAX_VALUE;
        }
        if (expected.equals(actual) || boxedName(expected).equals(boxedName(actual))) {
            return 0;
        }
        if (numeric(expected) && numeric(actual)) {
            return 1;
        }
        if (expected instanceof TypeRef.Declared declared && isObject(declared)) {
            return 4;
        }
        return 2;
    }

    public Optional<TypeRef> commonType(TypeRef left, TypeRef right) {
        left = readable(left);
        right = readable(right);
        if (left instanceof TypeRef.Null && !(right instanceof TypeRef.Primitive)) {
            return Optional.of(right);
        }
        if (right instanceof TypeRef.Null && !(left instanceof TypeRef.Primitive)) {
            return Optional.of(left);
        }
        if (left.equals(right) || boxedName(left).equals(boxedName(right))) {
            return Optional.of(left);
        }
        if (numeric(left) && numeric(right)) {
            return Optional.of(widerNumeric(left, right));
        }
        if (isAssignable(left, right)) {
            return Optional.of(left);
        }
        if (isAssignable(right, left)) {
            return Optional.of(right);
        }
        return Optional.empty();
    }

    public TypeRef readable(TypeRef type) {
        if (type instanceof TypeRef.Wildcard wildcard
                && wildcard.bound() == TypeRef.Wildcard.Bound.EXTENDS) {
            return readable(wildcard.type().orElseThrow());
        }
        if (type instanceof TypeRef.TypeVariable variable && variable.upperBound().isPresent()) {
            return readable(variable.upperBound().orElseThrow());
        }
        return type;
    }

    public Optional<DynamicReason> missingContractReason(TypeRef target) {
        TypeRef readable = readable(target);
        if (readable instanceof TypeRef.Declared declared
                && !builtIn(declared)
                && !contracts.containsKey(declared.name())) {
            return Optional.of(DynamicReason.MISSING_STATIC_TYPE);
        }
        return Optional.empty();
    }

    private List<ResolvedMember> members(
            TypeRef.Declared target, StaticMemberContract.Kind kind, String name) {
        ContractBinding binding = contracts.get(target.name());
        if (binding == null) {
            return List.of();
        }
        Map<String, TypeRef> substitutions = substitutions(binding.parameters(), target);
        List<ResolvedMember> result = new ArrayList<>();
        for (StaticMemberContract member : binding.contract().members()) {
            if (member.kind() == kind && member.name().equals(name)) {
                List<TypeRef> arguments = member.argumentTypes().stream()
                        .map(type -> memberType(type, binding, substitutions))
                        .toList();
                result.add(new ResolvedMember(
                        member, arguments, memberType(member.returnType(), binding, substitutions)));
            }
        }
        return List.copyOf(result);
    }

    private TypeRef memberType(String signature, ContractBinding binding, Map<String, TypeRef> substitutions) {
        return substitute(bindParameters(parser.parse(signature), binding.parameters()), substitutions);
    }

    /**
     * The type parameters a contract declares, in order. A parameter is a type variable, or a simple name with no
     * package and no arguments ({@code Box<Item>}), since javac keeps the name the source gave it.
     */
    private static List<TypeRef.TypeVariable> typeParameters(TypeRef.Declared declaration) {
        List<TypeRef.TypeVariable> result = new ArrayList<>();
        for (TypeRef formal : declaration.arguments()) {
            if (formal instanceof TypeRef.TypeVariable variable) {
                result.add(variable);
            } else if (formal instanceof TypeRef.Declared declared
                    && declared.arguments().isEmpty()
                    && declared.name().indexOf('.') < 0) {
                result.add(new TypeRef.TypeVariable(declared.name(), Optional.empty()));
            }
        }
        return List.copyOf(result);
    }

    /** Replaces the contract's type parameter names in a member type with the declared variables and their bounds. */
    private static TypeRef bindParameters(TypeRef type, List<TypeRef.TypeVariable> parameters) {
        if (parameters.isEmpty()) {
            return type;
        }
        Map<String, TypeRef> byName = new HashMap<>();
        for (TypeRef.TypeVariable parameter : parameters) {
            byName.put(parameter.name(), parameter);
        }
        return rename(type, byName);
    }

    private static TypeRef rename(TypeRef type, Map<String, TypeRef> parameters) {
        if (type instanceof TypeRef.TypeVariable variable && variable.upperBound().isEmpty()) {
            return parameters.getOrDefault(variable.name(), variable);
        }
        if (type instanceof TypeRef.Declared declared) {
            if (declared.arguments().isEmpty() && parameters.containsKey(declared.name())) {
                return parameters.get(declared.name());
            }
            return new TypeRef.Declared(
                    declared.name(),
                    declared.arguments().stream().map(argument -> rename(argument, parameters)).toList());
        }
        if (type instanceof TypeRef.Array array) {
            return new TypeRef.Array(rename(array.component(), parameters));
        }
        if (type instanceof TypeRef.Wildcard wildcard && wildcard.type().isPresent()) {
            return new TypeRef.Wildcard(wildcard.bound(), Optional.of(rename(wildcard.type().orElseThrow(), parameters)));
        }
        return type;
    }

    /**
     * Maps each type parameter to the argument {@code actual} gives it. A raw target gives none, so its members keep
     * the variable and read as its bound, or stay dynamic without one.
     */
    private static Map<String, TypeRef> substitutions(
            List<TypeRef.TypeVariable> parameters, TypeRef.Declared actual) {
        Map<String, TypeRef> result = new HashMap<>();
        int count = Math.min(parameters.size(), actual.arguments().size());
        for (int index = 0; index < count; index++) {
            TypeRef.TypeVariable parameter = parameters.get(index);
            TypeRef argument = actual.arguments().get(index);
            if (argument instanceof TypeRef.Wildcard wildcard
                    && wildcard.bound() != TypeRef.Wildcard.Bound.EXTENDS
                    && parameter.upperBound().isPresent()) {
                // Page<?> or Page<? super X> still reads its elements as the declared bound
                argument = parameter;
            }
            result.put(parameter.name(), argument);
        }
        return result;
    }

    private static TypeRef substitute(TypeRef type, Map<String, TypeRef> substitutions) {
        if (type instanceof TypeRef.TypeVariable variable) {
            return substitutions.getOrDefault(variable.name(), variable);
        }
        if (type instanceof TypeRef.Array array) {
            return new TypeRef.Array(substitute(array.component(), substitutions));
        }
        if (type instanceof TypeRef.Declared declared) {
            return new TypeRef.Declared(
                    declared.name(),
                    declared.arguments().stream()
                            .map(argument -> substitute(argument, substitutions))
                            .toList());
        }
        if (type instanceof TypeRef.Wildcard wildcard && wildcard.type().isPresent()) {
            return new TypeRef.Wildcard(
                    wildcard.bound(),
                    Optional.of(substitute(wildcard.type().orElseThrow(), substitutions)));
        }
        return type;
    }

    private static String boxedName(TypeRef type) {
        if (type instanceof TypeRef.Primitive primitive) {
            return BOXED.getOrDefault(primitive.name(), primitive.name());
        }
        if (type instanceof TypeRef.Declared declared) {
            return declared.name();
        }
        return type.signature();
    }

    private static TypeRef widerNumeric(TypeRef left, TypeRef right) {
        List<String> order = List.of(
                "java.lang.Byte",
                "java.lang.Short",
                "java.lang.Integer",
                "java.lang.Long",
                "java.lang.Float",
                "java.lang.Double",
                "java.math.BigInteger",
                "java.math.BigDecimal");
        String leftName = boxedName(left);
        String rightName = boxedName(right);
        return order.indexOf(leftName) >= order.indexOf(rightName) ? left : right;
    }

    private static boolean isObject(TypeRef.Declared type) {
        return type.name().equals("java.lang.Object") || type.name().equals("Object");
    }

    private static boolean isCollection(TypeRef.Declared type) {
        return COLLECTIONS.contains(type.name());
    }

    private static boolean isList(TypeRef.Declared type) {
        return LISTS.contains(type.name());
    }

    private static boolean isMap(TypeRef.Declared type) {
        return MAPS.contains(type.name());
    }

    private static boolean isCharacterSequence(TypeRef.Declared type) {
        return CHARACTER_SEQUENCES.contains(type.name());
    }

    private static boolean builtIn(TypeRef.Declared type) {
        return isObject(type)
                || isCollection(type)
                || isMap(type)
                || isCharacterSequence(type)
                || NUMERIC.contains(type.name())
                || type.name().equals("java.lang.Boolean")
                || type.name().equals("java.lang.Character")
                || type.name().equals(MAP_ENTRY)
                || type.name().equals(ITERATION_STATE.name());
    }

    public record ResolvedMember(
            StaticMemberContract contract,
            List<TypeRef> argumentTypes,
            TypeRef returnType) {
        public ResolvedMember {
            argumentTypes = List.copyOf(argumentTypes);
        }
    }

    private record ContractBinding(
            TypeRef.Declared declaration, List<TypeRef.TypeVariable> parameters, StaticTypeContract contract) {
    }
}
