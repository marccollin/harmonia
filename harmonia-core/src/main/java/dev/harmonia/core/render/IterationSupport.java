package dev.harmonia.core.render;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;

/** Converts values iterated by {@code comp:each} into lists. */
final class IterationSupport {
    private IterationSupport() {
    }

    static List<?> iterable(Object value) {
        if (value == null) return List.of();
        if (value instanceof List<?> list) return list;
        if (value instanceof Collection<?> collection) return new ArrayList<>(collection);
        if (value instanceof Map<?, ?> map) return new ArrayList<>(map.entrySet());
        if (value instanceof CharSequence sequence) {
            List<Object> values = new ArrayList<>(sequence.length());
            for (int index = 0; index < sequence.length(); index++) values.add(String.valueOf(sequence.charAt(index)));
            return values;
        }
        if (value.getClass().isArray()) {
            List<Object> values = new ArrayList<>(arrayLength(value));
            for (int index = 0; index < arrayLength(value); index++) values.add(arrayValue(value, index));
            return values;
        }
        return List.of(value);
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
