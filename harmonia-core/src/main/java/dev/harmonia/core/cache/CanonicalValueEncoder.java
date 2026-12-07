package dev.harmonia.core.cache;

import dev.harmonia.api.cache.CacheKeyEncoder;
import java.math.BigDecimal;
import java.time.temporal.TemporalAccessor;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Produces an unambiguous length-prefixed representation of values that are safe cache inputs.
 * Unsupported, cyclic, and excessively large object graphs are deliberately non-cacheable.
 */
public final class CanonicalValueEncoder {
    private static final System.Logger LOGGER = System.getLogger(CanonicalValueEncoder.class.getName());
    private static final int DEFAULT_MAX_NODES = 10_000;
    private static final int DEFAULT_MAX_CHARACTERS = 1_000_000;
    private final int maxNodes;
    private final int maxCharacters;
    private final List<RegisteredEncoder<?>> encoders = new ArrayList<>();

    public CanonicalValueEncoder() {
        this(DEFAULT_MAX_NODES, DEFAULT_MAX_CHARACTERS);
    }

    public CanonicalValueEncoder(int maxNodes, int maxCharacters) {
        if (maxNodes < 1 || maxCharacters < 1) {
            throw new IllegalArgumentException("cache encoding limits must be positive");
        }
        this.maxNodes = maxNodes;
        this.maxCharacters = maxCharacters;
    }

    public <T> CanonicalValueEncoder register(Class<T> type, CacheKeyEncoder<? super T> encoder) {
        encoders.add(new RegisteredEncoder<>(Objects.requireNonNull(type, "type"), Objects.requireNonNull(encoder, "encoder")));
        return this;
    }

    public Optional<String> encode(Object value) {
        try {
            StringBuilder output = new StringBuilder();
            append(value, output, new IdentityHashMap<>(), new Counter());
            return Optional.of(output.toString());
        } catch (NotCacheable exception) {
            LOGGER.log(System.Logger.Level.DEBUG, "Value is not cacheable; skipping fragment cache", exception);
            return Optional.empty();
        }
    }

    private void append(Object value, StringBuilder output, IdentityHashMap<Object, Boolean> visiting, Counter counter) {
        if (++counter.nodes > maxNodes) throw new NotCacheable();
        if (value == null) {
            token(output, "null", "");
        } else if (value instanceof Boolean bool) {
            token(output, "bool", bool.toString());
        } else if (value instanceof Number number) {
            token(output, "number", new BigDecimal(number.toString()).stripTrailingZeros().toPlainString());
        } else if (value instanceof Character character) {
            token(output, "string", character.toString());
        } else if (value instanceof CharSequence sequence) {
            token(output, "string", sequence.toString());
        } else if (value instanceof Enum<?> enumeration) {
            token(output, "enum", enumeration.getDeclaringClass().getName() + "#" + enumeration.name());
        } else if (value instanceof TemporalAccessor temporal) {
            token(output, "temporal", value.getClass().getName() + "#" + temporal);
        } else if (value.getClass().isArray()) {
            enter(value, visiting);
            try {
                int length = arrayLength(value);
                token(output, "array", Integer.toString(length));
                for (int index = 0; index < length; index++) append(arrayValue(value, index), output, visiting, counter);
            } finally {
                visiting.remove(value);
            }
        } else if (value instanceof List<?> list) {
            enter(value, visiting);
            try {
                token(output, "list", Integer.toString(list.size()));
                for (Object item : list) append(item, output, visiting, counter);
            } finally {
                visiting.remove(value);
            }
        } else if (value instanceof Map<?, ?> map) {
            enter(value, visiting);
            try {
                token(output, "map", Integer.toString(map.size()));
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    append(entry.getKey(), output, visiting, counter);
                    append(entry.getValue(), output, visiting, counter);
                }
            } finally {
                visiting.remove(value);
            }
        } else {
            Object encoded = custom(value);
            if (encoded == value) throw new NotCacheable();
            append(encoded, output, visiting, counter);
        }
        if (output.length() > maxCharacters) throw new NotCacheable();
    }

    private Object custom(Object value) {
        for (RegisteredEncoder<?> entry : encoders) {
            if (entry.type.isInstance(value)) return entry.encode(value);
        }
        return value;
    }

    private static void enter(Object value, IdentityHashMap<Object, Boolean> visiting) {
        if (visiting.put(value, Boolean.TRUE) != null) throw new NotCacheable();
    }

    private static void token(StringBuilder output, String type, String value) {
        output.append(type).append(':').append(value.length()).append(':').append(value).append(';');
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

    private static final class Counter {
        private int nodes;
    }

    private static final class NotCacheable extends RuntimeException {
        private static final long serialVersionUID = 1L;

        private NotCacheable() {
            super(null, null, false, false);
        }
    }

    private record RegisteredEncoder<T>(Class<T> type, CacheKeyEncoder<? super T> encoder) {
        private Object encode(Object value) {
            return encoder.encode(type.cast(value));
        }
    }
}
