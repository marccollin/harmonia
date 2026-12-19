package dev.harmonia.core.expression;

import dev.harmonia.api.access.AccessMember;
import dev.harmonia.api.access.AccessResult;
import dev.harmonia.api.access.ModelAccessor;
import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.render.RenderFrame;
import dev.harmonia.core.type.CallableResolver;

import java.math.BigDecimal;
import java.util.Collection;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Evaluates expression trees against scoped variables and generated model accessors. */
public final class ExpressionEvaluator {
    private static final Object UNRESOLVED = new Object();
    private final ModelAccessorRegistry accessors;
    private final ConcurrentMap<Class<?>, Optional<ModelAccessor>> accessorCache = new ConcurrentHashMap<>();
    private final ConcurrentMap<Class<?>, Map<String, Integer>> propertyCache = new ConcurrentHashMap<>();
    private final ClassValue<TypeReader> readers = new ClassValue<>() {
        @Override
        protected TypeReader computeValue(Class<?> type) {
            Optional<ModelAccessor> found = accessor(type);
            if (found.isEmpty()) {
                return new TypeReader(null, Map.of());
            }
            Map<String, Integer> properties = new HashMap<>();
            for (AccessMember member : found.get().members()) {
                if (member.kind() == AccessMember.Kind.PROPERTY) {
                    properties.put(member.name(), member.id());
                }
            }
            return new TypeReader(found.get(), Map.copyOf(properties));
        }
    };

    private record TypeReader(ModelAccessor accessor, Map<String, Integer> properties) {
    }

    /** Marker returned by the fast-path reads where the interpreter would yield an unresolved value. */
    public static final Object UNRESOLVED_VALUE = UNRESOLVED;

    /** Inline cache for one property read site of a generated renderer. */
    public static final class PropertySite {
        private final String name;
        private volatile Entry entry;

        public PropertySite(String name) {
            this.name = Objects.requireNonNull(name, "name");
        }

        private record Entry(ExpressionEvaluator owner, Class<?> type, ModelAccessor accessor, int id) {
        }
    }

    /**
     * Reads a property like the interpreter does, but caches the accessor of the last target class at
     * {@code site}. Returns {@link #UNRESOLVED_VALUE} for a missing value or an unresolved input.
     */
    public Object readProperty(PropertySite site, Object target) {
        if (target == null || target == UNRESOLVED) return UNRESOLVED;
        PropertySite.Entry cached = site.entry;
        if (cached != null && cached.type == target.getClass() && cached.owner == this) {
            AccessResult result = cached.accessor.read(target, cached.id);
            return result.status() == AccessResult.Status.UNRESOLVED ? UNRESOLVED : result.value();
        }
        if (target instanceof Map<?, ?> || target instanceof Map.Entry<?, ?>
                || target instanceof RenderFrame.IterationState
                || (target instanceof CharSequence && site.name.equals("length"))) {
            return readSpecial(target, site.name);
        }
        TypeReader reader = readers.get(target.getClass());
        Integer id = reader.accessor == null ? null : reader.properties.get(site.name);
        if (id == null) return UNRESOLVED;
        site.entry = new PropertySite.Entry(this, target.getClass(), reader.accessor, id);
        AccessResult result = reader.accessor.read(target, id);
        return result.status() == AccessResult.Status.UNRESOLVED ? UNRESOLVED : result.value();
    }

    /**
     * Property reads for the types that never use a generated accessor (Map, Map.Entry, loop state,
     * string length). Used by {@link #readProperty}, before any accessor cache is consulted.
     */
    private static Object readSpecial(Object target, String name) {
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(name) ? map.get(name) : UNRESOLVED;
        }
        if (target instanceof Map.Entry<?, ?> entry) {
            return switch (name) {
                case "key" -> entry.getKey();
                case "value" -> entry.getValue();
                default -> UNRESOLVED;
            };
        }
        if (target instanceof RenderFrame.IterationState iteration) {
            return switch (name) {
                case "index" -> iteration.index();
                case "count" -> iteration.count();
                case "first" -> iteration.first();
                case "last" -> iteration.last();
                case "odd" -> iteration.odd();
                case "even" -> iteration.even();
                default -> UNRESOLVED;
            };
        }
        return ((CharSequence) target).length();
    }

    public static Object add(Object left, Object right) {
        return left instanceof Number && right instanceof Number
                ? number(left).add(number(right))
                : string(left) + string(right);
    }

    public static Object negate(Object value) {
        return number(value).negate();
    }

    public static boolean lessThan(Object left, Object right) {
        return compare(left, right) < 0;
    }

    public static boolean lessOrEqual(Object left, Object right) {
        return compare(left, right) <= 0;
    }

    public static boolean greaterThan(Object left, Object right) {
        return compare(left, right) > 0;
    }

    public static boolean greaterOrEqual(Object left, Object right) {
        return compare(left, right) >= 0;
    }
    private final ThreadLocal<UnresolvedState> unresolvedState =
            ThreadLocal.withInitial(UnresolvedState::new);

    public ExpressionEvaluator(ModelAccessorRegistry accessors) {
        this.accessors = Objects.requireNonNull(accessors, "accessors");
    }

    /*
     * Expressions are evaluated by evaluateValueForRendering, then evaluate, call, read and
     * index. They return the value itself, or the UNRESOLVED marker, and allocate nothing. The
     * interpreter (RenderProgramExecutor through ValueResolver) and the compiled renderers, when they
     * fall back, both use them.
     *
     * How an expression maps to a method:
     *
     * - target.name (no parentheses) is a property: read. readSpecial is the same lookup for the
     *   compiled renderers' per-site cache (readProperty). On a Map it reads the key "name"; on a
     *   Map.Entry it reads key and value.
     * - target.name(args) is a method call: call. JDK types have no generated accessor, so their
     *   methods (size, values, containsKey, ...) are written by hand there. Other types call members of
     *   their generated accessor.
     * - target[index] is an index: index.
     *
     * A property and a method with the same name never clash: m.values reads the key "values" of a Map,
     * while m.values() returns its values.
     */
        public Object evaluateValueForRendering(Expression expression, RenderFrame frame) {
        UnresolvedState state = unresolvedState.get();
        state.source = null;
        try {
            return evaluate(expression, frame, state);
        } finally {
            state.source = null;
        }
    }

    public boolean isUnresolvedValue(Object value) {
        return value == UNRESOLVED;
    }

    /** Evaluates an expression to its value, or {@code UNRESOLVED} when a part of it cannot be resolved. */
    private Object evaluate(Expression expression, RenderFrame frame, UnresolvedState state) {
        if (expression instanceof Expression.Literal literal) {
            return literal.value();
        }
        if (expression instanceof Expression.Url url) {
            return evaluate(url.value(), frame, state);
        }
        if (expression instanceof Expression.Variable variable) {
            frame.find(variable.name(), state.lookup);
            return state.lookup.found() ? state.lookup.value() : unresolved(state, expression);
        }
        if (expression instanceof Expression.Property property) {
            Object target = evaluate(property.target(), frame, state);
            return target == UNRESOLVED ? target : read(target, property.name(), expression, state);
        }
        if (expression instanceof Expression.Index index) {
            Object target = evaluate(index.target(), frame, state);
            Object key = evaluate(index.index(), frame, state);
            if (target == UNRESOLVED) return target;
            return key == UNRESOLVED ? key : index(target, key, expression, state);
        }
        if (expression instanceof Expression.Call call) {
            return call(call, frame, state);
        }
        if (expression instanceof Expression.Unary unary) {
            Object operand = evaluate(unary.operand(), frame, state);
            if (operand == UNRESOLVED) return operand;
            return switch (unary.operator()) {
                case "not" -> !truthy(operand);
                case "-" -> number(operand).negate();
                default -> unresolved(state, expression);
            };
        }
        if (expression instanceof Expression.Binary binary) {
            Object left = evaluate(binary.left(), frame, state);
            if (left == UNRESOLVED) return left;
            if (binary.operator().equals("and") && !truthy(left)) return false;
            if (binary.operator().equals("or") && truthy(left)) return true;
            Object right = evaluate(binary.right(), frame, state);
            if (right == UNRESOLVED) return right;
            return binary(binary.operator(), left, right, expression, state);
        }
        if (expression instanceof Expression.Elvis elvis) {
            Object left = evaluate(elvis.left(), frame, state);
            return left == UNRESOLVED || left != null ? left : evaluate(elvis.right(), frame, state);
        }
        Expression.Ternary ternary = (Expression.Ternary) expression;
        Object condition = evaluate(ternary.condition(), frame, state);
        return condition == UNRESOLVED
                ? condition
                : evaluate(truthy(condition) ? ternary.whenTrue() : ternary.whenFalse(), frame, state);
    }

    /** A method call such as {@code m.containsKey(k)}, returning the bare value. */
    private Object call(Expression.Call call, RenderFrame frame, UnresolvedState state) {
        if (!(call.target() instanceof Expression.Property property)) {
            return unresolved(state, call);
        }
        Object target = evaluate(property.target(), frame, state);
        if (target == UNRESOLVED) return target;
        Object[] arguments = new Object[call.arguments().size()];
        for (int index = 0; index < arguments.length; index++) {
            Object argument = evaluate(call.arguments().get(index), frame, state);
            if (argument == UNRESOLVED) return argument;
            arguments[index] = argument;
        }

        // Read-only methods of JDK Map and Collection, written by hand because they have no generated accessor.
        if (target instanceof Map<?, ?> map) {
            switch (property.name()) {
                case "values" -> {
                    if (arguments.length == 0) return map.values();
                }
                case "keySet" -> {
                    if (arguments.length == 0) return map.keySet();
                }
                case "get" -> {
                    if (arguments.length == 1) return get(map, arguments[0]);
                }
                case "containsKey" -> {
                    if (arguments.length == 1) return containsKey(map, arguments[0]);
                }
                case "containsValue" -> {
                    if (arguments.length == 1) return containsValue(map, arguments[0]);
                }
                case "isEmpty" -> {
                    if (arguments.length == 0) return map.isEmpty();
                }
            }
        }

        if (target instanceof Collection<?> collection) {
            switch (property.name()) {
                case "isEmpty" -> {
                    if (arguments.length == 0) return collection.isEmpty();
                }
                case "contains" -> {
                    if (arguments.length == 1) return contains(collection, arguments[0]);
                }
            }
        }

        if (arguments.length == 0 && property.name().equals("size")
                && (target instanceof Collection<?> || target instanceof Map<?, ?> || target instanceof CharSequence)) {
            return target instanceof CharSequence sequence
                    ? sequence.length()
                    : target instanceof Map<?, ?> map ? map.size() : ((Collection<?>) target).size();
        }
        Optional<ModelAccessor> accessor = accessor(target);
        if (accessor.isEmpty()) return unresolved(state, call);
        var member = CallableResolver.resolveRuntime(accessor.get().members(), property.name(), arguments).member();
        if (member.isEmpty()) return unresolved(state, call);
        return raw(accessor.get().invoke(
                target,
                member.get().id(),
                CallableResolver.coerceArguments(member.get(), arguments)), call, state);
    }

    /** A property such as {@code m.a} or {@code e.key}, without parentheses. */
    private Object read(Object target, String name, Expression source, UnresolvedState state) {
        if (target == null) return unresolved(state, source);
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(name) ? map.get(name) : unresolved(state, source);
        }
        if (target instanceof Map.Entry<?, ?> entry) {
            return switch (name) {
                case "key" -> entry.getKey();
                case "value" -> entry.getValue();
                default -> unresolved(state, source);
            };
        }
        if (target instanceof RenderFrame.IterationState iteration) {
            return switch (name) {
                case "index" -> iteration.index();
                case "count" -> iteration.count();
                case "first" -> iteration.first();
                case "last" -> iteration.last();
                case "odd" -> iteration.odd();
                case "even" -> iteration.even();
                default -> unresolved(state, source);
            };
        }
        if (name.equals("length") && target instanceof CharSequence sequence) return sequence.length();
        TypeReader reader = readers.get(target.getClass());
        if (reader.accessor == null) return unresolved(state, source);
        Map<String, Integer> properties = reader.properties;
        Integer memberId = properties.get(name);
        return memberId == null ? unresolved(state, source) : raw(reader.accessor.read(target, memberId), source, state);
    }

    /** {@code target[index]}. */
    private Object index(Object target, Object index, Expression source, UnresolvedState state) {
        if (target == null) return unresolved(state, source);
        if (target instanceof Map<?, ?> map) {
            return containsKey(map, index) ? get(map, index) : unresolved(state, source);
        }
        if (!(index instanceof Number number)) return unresolved(state, source);
        int position = number.intValue();
        if (position < 0) return unresolved(state, source);
        if (isArray(target)) {
            return position < arrayLength(target)
                    ? arrayValue(target, position)
                    : unresolved(state, source);
        }
        if (target instanceof List<?> list) {
            return position < list.size() ? list.get(position) : unresolved(state, source);
        }
        if (target instanceof CharSequence sequence) {
            return position < sequence.length()
                    ? String.valueOf(sequence.charAt(position))
                    : unresolved(state, source);
        }
        Optional<ModelAccessor> accessor = accessor(target);
        return accessor.isEmpty()
                ? unresolved(state, source)
                : raw(accessor.get().index(target, index), source, state);
    }

    private Object binary(
            String operator, Object left, Object right, Expression source, UnresolvedState state) {
        return switch (operator) {
            case "+" -> left instanceof Number && right instanceof Number
                    ? number(left).add(number(right))
                    : string(left) + string(right);
            case "==" -> equalValues(left, right);
            case "!=" -> !equalValues(left, right);
            case "<" -> compare(left, right) < 0;
            case "<=" -> compare(left, right) <= 0;
            case ">" -> compare(left, right) > 0;
            case ">=" -> compare(left, right) >= 0;
            case "and" -> truthy(left) && truthy(right);
            case "or" -> truthy(left) || truthy(right);
            default -> unresolved(state, source);
        };
    }

    private static Object raw(AccessResult result, Expression source, UnresolvedState state) {
        return result.status() == AccessResult.Status.UNRESOLVED
                ? unresolved(state, source)
                : result.value();
    }

    private static Object unresolved(UnresolvedState state, Expression source) {
        if (state.source == null) state.source = source;
        return UNRESOLVED;
    }

    private static final class UnresolvedState {
        private Expression source;
        private final RenderFrame.LookupState lookup = new RenderFrame.LookupState();
    }

    private static boolean isArray(Object value) {
        return value != null && value.getClass().isArray();
    }

    private Optional<ModelAccessor> accessor(Object target) {
        if (target == null) return Optional.empty();
        return accessor(target.getClass());
    }

    private Optional<ModelAccessor> accessor(Class<?> modelType) {
        Optional<ModelAccessor> cached = accessorCache.get(modelType);
        if (cached != null) return cached;
        Optional<ModelAccessor> discovered = accessors.find(modelType);
        Optional<ModelAccessor> previous = accessorCache.putIfAbsent(modelType, discovered);
        return previous == null ? discovered : previous;
    }

    /** Like {@link Collection#contains} but numbers match across types, as with {@code ==}. */
    private static boolean contains(Collection<?> collection, Object value) {
        if (!(value instanceof Number)) return collection.contains(value);
        for (Object candidate : collection) {
            if (equalValues(candidate, value)) return true;
        }
        return false;
    }

    /** Like {@link Map#get} but numbers match across types, as with {@code ==}. */
    private static Object get(Map<?, ?> map, Object key) {
        Object value = map.get(key);
        if (value != null || !(key instanceof Number)) return value;
        for (Map.Entry<?, ?> entry : map.entrySet()) {
            if (equalValues(entry.getKey(), key)) return entry.getValue();
        }
        return null;
    }

    /** Like {@link Map#containsKey} but numbers match across types, as with {@code ==}. */
    private static boolean containsKey(Map<?, ?> map, Object key) {
        if (map.containsKey(key)) return true;
        if (!(key instanceof Number)) return false;
        for (Object candidate : map.keySet()) {
            if (equalValues(candidate, key)) return true;
        }
        return false;
    }

    /** Like {@link Map#containsValue} but numbers match across types, as with {@code ==}. */
    private static boolean containsValue(Map<?, ?> map, Object value) {
        if (!(value instanceof Number)) return map.containsValue(value);
        for (Object candidate : map.values()) {
            if (equalValues(candidate, value)) return true;
        }
        return false;
    }

    public static boolean equalValues(Object left, Object right) {
        if (left instanceof Number && right instanceof Number) {
            return compare(left, right) == 0;
        }
        return Objects.equals(left, right);
    }

    public static boolean truthy(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) return false;
        if (value instanceof CharSequence s) return !s.isEmpty();
        if (value instanceof Collection<?> c) return !c.isEmpty();
        if (value instanceof Map<?, ?> m) return !m.isEmpty();
        return !isArray(value) || arrayLength(value) > 0;
    }

    public static String string(Object value) {
        return value == null ? "" : value instanceof BigDecimal decimal ? decimal.stripTrailingZeros().toPlainString() : String.valueOf(value);
    }

    private static BigDecimal number(Object value) {
        if (value instanceof BigDecimal number) {
            return number;
        }
        if (value instanceof Number number) {
            return new BigDecimal(number.toString());
        }
        throw new IllegalArgumentException("Expected numeric value");
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private static int compare(Object left, Object right) {
        if (left instanceof Number && right instanceof Number) {
            return number(left).compareTo(number(right));
        }
        if (left instanceof Comparable comparable && left.getClass().isInstance(right)) {
            return comparable.compareTo(right);
        }
        throw new IllegalArgumentException("Values are not comparable");
    }

    private static int arrayLength(Object value) {
        if (value instanceof Object[] array) return array.length;
        if (value instanceof int[] array) return array.length;
        if (value instanceof long[] array) return array.length;
        if (value instanceof double[] array) return array.length;
        if (value instanceof float[] array) return array.length;
        if (value instanceof short[] array) return array.length;
        if (value instanceof byte[] array) return array.length;
        if (value instanceof char[] array) return array.length;
        return ((boolean[]) value).length;
    }

    private static Object arrayValue(Object value, int index) {
        if (value instanceof Object[] array) return array[index];
        if (value instanceof int[] array) return array[index];
        if (value instanceof long[] array) return array[index];
        if (value instanceof double[] array) return array[index];
        if (value instanceof float[] array) return array[index];
        if (value instanceof short[] array) return array[index];
        if (value instanceof byte[] array) return array[index];
        if (value instanceof char[] array) return String.valueOf(array[index]);
        return ((boolean[]) value)[index];
    }

}
