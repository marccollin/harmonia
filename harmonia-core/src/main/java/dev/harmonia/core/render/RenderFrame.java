package dev.harmonia.core.render;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Holds the root model and nested local scopes for one rendering invocation. */
public final class RenderFrame {
    private final Deque<Map<String, Object>> scopes = new ArrayDeque<>();

    public RenderFrame(Map<String, Object> variables) {
        scopes.push(java.util.Collections.unmodifiableMap(new LinkedHashMap<>(variables)));
    }

    public Lookup find(String name) {
        for (Map<String, Object> scope : scopes) {
            if (scope.containsKey(name)) {
                return new Lookup(true, scope.get(name));
            }
        }
        return new Lookup(false, null);
    }

    public void find(String name, LookupState result) {
        result.found = false;
        result.value = null;
        for (Map<String, Object> scope : scopes) {
            Object value = scope.get(name);
            if (value != null || scope.containsKey(name)) {
                result.found = true;
                result.value = value;
                return;
            }
        }
    }

    public Scope push(Map<String, ?> values) {
        Objects.requireNonNull(values, "values");
        Map<String, Object> copy = new LinkedHashMap<>();
        values.forEach((key, value) -> copy.put(Objects.requireNonNull(key, "name"), value));
        scopes.push(java.util.Collections.unmodifiableMap(copy));
        return () -> scopes.pop();
    }

    public IterationScope pushIteration(String itemName, String stateName) {
        Map<String, Object> values = new LinkedHashMap<>(2);
        values.put(Objects.requireNonNull(itemName, "itemName"), null);
        values.put(Objects.requireNonNull(stateName, "stateName"), null);
        scopes.push(values);
        return new IterationScope(values, itemName, stateName);
    }

    public final class IterationScope implements Scope {
        private final Map<String, Object> values;
        private final String itemName;
        private final String stateName;

        private IterationScope(Map<String, Object> values, String itemName, String stateName) {
            this.values = values;
            this.itemName = itemName;
            this.stateName = stateName;
        }

        public void set(Object item, IterationState state) {
            values.put(itemName, item);
            values.put(stateName, state);
        }

        @Override
        public void close() {
            scopes.pop();
        }
    }

    public record IterationState(int index, int count, boolean first, boolean last, boolean odd, boolean even) {
        public IterationState {
            if (index < 0 || count != index + 1 || odd == even) {
                throw new IllegalArgumentException("Invalid iteration state");
            }
        }

        static IterationState at(int index, int size) {
            return new IterationState(index, index + 1, index == 0, index + 1 == size, index % 2 == 1, index % 2 == 0);
        }
    }

    public record Lookup(boolean found, Object value) {
    }

    public static final class LookupState {
        private boolean found;
        private Object value;

        public boolean found() {
            return found;
        }

        public Object value() {
            return value;
        }
    }

    @FunctionalInterface
    public interface Scope extends AutoCloseable {
        @Override
        void close();
    }
}
