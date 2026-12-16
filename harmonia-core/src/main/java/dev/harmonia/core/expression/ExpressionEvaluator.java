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
        if (target instanceof Map<?, ?> || target instanceof RenderFrame.IterationState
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

    private static Object readSpecial(Object target, String name) {
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(name) ? map.get(name) : UNRESOLVED;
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

    public Result evaluate(Expression expression, RenderFrame frame) {
        if (expression instanceof Expression.Literal literal) {
            return Result.value(literal.value());
        }
        if (expression instanceof Expression.Url url) {
            return evaluate(url.value(), frame);
        }
        if (expression instanceof Expression.Variable variable) {
            RenderFrame.Lookup value = frame.find(variable.name());
            return value.found() ? Result.value(value.value()) : Result.unresolved(expression);
        }
        if (expression instanceof Expression.Property property) {
            Result target = evaluate(property.target(), frame);
            return target.unresolved ? target : read(target.value, property.name(), expression);
        }
        if (expression instanceof Expression.Index index) {
            Result target = evaluate(index.target(), frame);
            Result key = evaluate(index.index(), frame);
            return target.unresolved ? target : key.unresolved ? key : index(target.value, key.value, expression);
        }
        if (expression instanceof Expression.Call call) {
            return call(call, frame);
        }
        if (expression instanceof Expression.Unary unary) {
            Result operand = evaluate(unary.operand(), frame);
            if (operand.unresolved) {
                return operand;
            }
            return switch (unary.operator()) {
                case "not" -> Result.value(!truthy(operand.value));
                case "-" -> Result.value(number(operand.value).negate());
                default -> Result.unresolved(expression);
            };
        }
        if (expression instanceof Expression.Binary binary) {
            Result left = evaluate(binary.left(), frame);
            if (left.unresolved) {
                return left;
            }
            if (binary.operator().equals("and") && !truthy(left.value)) {
                return Result.value(false);
            }
            if (binary.operator().equals("or") && truthy(left.value)) {
                return Result.value(true);
            }
            Result right = evaluate(binary.right(), frame);
            if (right.unresolved) {
                return right;
            }
            return binary(binary.operator(), left.value, right.value);
        }
        if (expression instanceof Expression.Elvis elvis) {
            Result left = evaluate(elvis.left(), frame);
            return left.unresolved || left.value != null ? left : evaluate(elvis.right(), frame);
        }
        Expression.Ternary ternary = (Expression.Ternary) expression;
        Result condition = evaluate(ternary.condition(), frame);
        return condition.unresolved
                ? condition
                : evaluate(truthy(condition.value) ? ternary.whenTrue() : ternary.whenFalse(), frame);
    }

    public Object evaluateValueForRendering(Expression expression, RenderFrame frame) {
        UnresolvedState state = unresolvedState.get();
        state.source = null;
        try {
            return evaluateRaw(expression, frame, state);
        } finally {
            state.source = null;
        }
    }

    public boolean isUnresolvedValue(Object value) {
        return value == UNRESOLVED;
    }

    private Object evaluateRaw(Expression expression, RenderFrame frame, UnresolvedState state) {
        if (expression instanceof Expression.Literal literal) {
            return literal.value();
        }
        if (expression instanceof Expression.Url url) {
            return evaluateRaw(url.value(), frame, state);
        }
        if (expression instanceof Expression.Variable variable) {
            frame.find(variable.name(), state.lookup);
            return state.lookup.found() ? state.lookup.value() : unresolved(state, expression);
        }
        if (expression instanceof Expression.Property property) {
            Object target = evaluateRaw(property.target(), frame, state);
            return target == UNRESOLVED ? target : readRaw(target, property.name(), expression, state);
        }
        if (expression instanceof Expression.Index index) {
            Object target = evaluateRaw(index.target(), frame, state);
            Object key = evaluateRaw(index.index(), frame, state);
            if (target == UNRESOLVED) return target;
            return key == UNRESOLVED ? key : indexRaw(target, key, expression, state);
        }
        if (expression instanceof Expression.Call call) {
            return callRaw(call, frame, state);
        }
        if (expression instanceof Expression.Unary unary) {
            Object operand = evaluateRaw(unary.operand(), frame, state);
            if (operand == UNRESOLVED) return operand;
            return switch (unary.operator()) {
                case "not" -> !truthy(operand);
                case "-" -> number(operand).negate();
                default -> unresolved(state, expression);
            };
        }
        if (expression instanceof Expression.Binary binary) {
            Object left = evaluateRaw(binary.left(), frame, state);
            if (left == UNRESOLVED) return left;
            if (binary.operator().equals("and") && !truthy(left)) return false;
            if (binary.operator().equals("or") && truthy(left)) return true;
            Object right = evaluateRaw(binary.right(), frame, state);
            if (right == UNRESOLVED) return right;
            return binaryRaw(binary.operator(), left, right, expression, state);
        }
        if (expression instanceof Expression.Elvis elvis) {
            Object left = evaluateRaw(elvis.left(), frame, state);
            return left == UNRESOLVED || left != null ? left : evaluateRaw(elvis.right(), frame, state);
        }
        Expression.Ternary ternary = (Expression.Ternary) expression;
        Object condition = evaluateRaw(ternary.condition(), frame, state);
        return condition == UNRESOLVED
                ? condition
                : evaluateRaw(truthy(condition) ? ternary.whenTrue() : ternary.whenFalse(), frame, state);
    }

    private Object callRaw(Expression.Call call, RenderFrame frame, UnresolvedState state) {
        if (!(call.target() instanceof Expression.Property property)) {
            return unresolved(state, call);
        }
        Object target = evaluateRaw(property.target(), frame, state);
        if (target == UNRESOLVED) return target;
        Object[] arguments = new Object[call.arguments().size()];
        for (int index = 0; index < arguments.length; index++) {
            Object argument = evaluateRaw(call.arguments().get(index), frame, state);
            if (argument == UNRESOLVED) return argument;
            arguments[index] = argument;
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

    private Object readRaw(Object target, String name, Expression source, UnresolvedState state) {
        if (target == null) return unresolved(state, source);
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(name) ? map.get(name) : unresolved(state, source);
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

    private Object indexRaw(Object target, Object index, Expression source, UnresolvedState state) {
        if (target == null) return unresolved(state, source);
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(index) ? map.get(index) : unresolved(state, source);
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

    private Object binaryRaw(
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

    private Result call(Expression.Call call, RenderFrame frame) {
        if (!(call.target() instanceof Expression.Property property)) {
            return Result.unresolved(call);
        }
        Result target = evaluate(property.target(), frame);
        if (target.unresolved) {
            return target;
        }
        Object[] arguments = new Object[call.arguments().size()];
        for (int index = 0; index < arguments.length; index++) {
            Result argument = evaluate(call.arguments().get(index), frame);
            if (argument.unresolved) {
                return argument;
            }
            arguments[index] = argument.value;
        }
        if (arguments.length == 0 && property.name().equals("size")
                && (target.value instanceof Collection<?> || target.value instanceof Map<?, ?> || target.value instanceof CharSequence)) {
            return Result.value(target.value instanceof CharSequence sequence
                    ? sequence.length()
                    : target.value instanceof Map<?, ?> map ? map.size() : ((Collection<?>) target.value).size());
        }
        return accessor(target.value)
                .flatMap(accessor -> CallableResolver.resolveRuntime(
                                accessor.members(), property.name(), arguments)
                        .member()
                        .map(member -> result(accessor.invoke(
                                target.value,
                                member.id(),
                                CallableResolver.coerceArguments(member, arguments)), call)))
                .orElseGet(() -> Result.unresolved(call));
    }

    private Result read(Object target, String name, Expression source) {
        if (target == null) {
            return Result.unresolved(source);
        }
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(name) ? Result.value(map.get(name)) : Result.unresolved(source);
        }
        if (target instanceof RenderFrame.IterationState state) {
            return switch (name) {
                case "index" -> Result.value(state.index());
                case "count" -> Result.value(state.count());
                case "first" -> Result.value(state.first());
                case "last" -> Result.value(state.last());
                case "odd" -> Result.value(state.odd());
                case "even" -> Result.value(state.even());
                default -> Result.unresolved(source);
            };
        }
        if (name.equals("length") && target instanceof CharSequence sequence) {
            return Result.value(sequence.length());
        }
        Optional<ModelAccessor> accessor = accessor(target);
        if (accessor.isEmpty()) {
            return Result.unresolved(source);
        }
        Integer memberId = propertyCache.computeIfAbsent(target.getClass(), ignored -> {
            Map<String, Integer> properties = new HashMap<>();
            for (AccessMember member : accessor.get().members()) {
                if (member.kind() == AccessMember.Kind.PROPERTY) {
                    properties.put(member.name(), member.id());
                }
            }
            return Map.copyOf(properties);
        }).get(name);
        return memberId == null
                ? Result.unresolved(source)
                : result(accessor.get().read(target, memberId), source);
    }

    private static boolean isArray(Object value) {
        return value != null && value.getClass().isArray();
    }

    private Result index(Object target, Object index, Expression source) {
        if (target == null) return Result.unresolved(source);
        if (target instanceof Map<?, ?> map) {
            return map.containsKey(index)
                    ? Result.value(map.get(index))
                    : Result.unresolved(source);
        }
        if (!(index instanceof Number number)) return Result.unresolved(source);
        int position = number.intValue();
        if (position < 0) return Result.unresolved(source);
        if (isArray(target)) {
            return position < arrayLength(target)
                    ? Result.value(arrayValue(target, position))
                    : Result.unresolved(source);
        }
        if (target instanceof List<?> list) {
            return position < list.size()
                    ? Result.value(list.get(position))
                    : Result.unresolved(source);
        }
        if (target instanceof CharSequence sequence) {
            return position < sequence.length()
                    ? Result.value(String.valueOf(sequence.charAt(position)))
                    : Result.unresolved(source);
        }
        return accessor(target)
                .map(a -> result(a.index(target, index), source))
                .orElseGet(() -> Result.unresolved(source));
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

    private static Result result(AccessResult result, Expression source) {
        return result.status() == AccessResult.Status.UNRESOLVED ? Result.unresolved(source) : Result.value(result.value());
    }

    private static Result binary(String operator, Object left, Object right) {
        return switch (operator) {
            case "+" -> Result.value(
                    left instanceof Number && right instanceof Number
                            ? number(left).add(number(right))
                            : string(left) + string(right));
            case "==" -> Result.value(equalValues(left, right));
            case "!=" -> Result.value(!equalValues(left, right));
            case "<" -> Result.value(compare(left, right) < 0);
            case "<=" -> Result.value(compare(left, right) <= 0);
            case ">" -> Result.value(compare(left, right) > 0);
            case ">=" -> Result.value(compare(left, right) >= 0);
            case "and" -> Result.value(truthy(left) && truthy(right));
            case "or" -> Result.value(truthy(left) || truthy(right));
            default -> Result.unresolved(null);
        };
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

    public record Result(Object value, boolean unresolved, Expression source) {
        static Result value(Object value) {
            return new Result(value, false, null);
        }

        static Result unresolved(Expression source) {
            return new Result(null, true, source);
        }
    }
}
