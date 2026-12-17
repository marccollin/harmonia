package dev.harmonia.core.render;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Holds the root model and nested local scopes for one rendering invocation. */
public final class RenderFrame {
    private static final Layer[] NO_LAYERS = new Layer[0];

    private Layer[] layers = NO_LAYERS;
    private int size;
    private Map<String, Object> base;
    private Map<String, Object> overlay;

    public RenderFrame(Map<String, Object> variables) {
        base = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(variables));
    }

    private RenderFrame() {}

    /** Stacks {@code overlay} over {@code base} without copying; neither map may be modified afterwards. */
    static RenderFrame layered(Map<String, Object> base, Map<String, Object> overlay) {
        RenderFrame frame = new RenderFrame();
        frame.base = base;
        if (!overlay.isEmpty() && overlay != base) {
            frame.overlay = overlay;
        }
        return frame;
    }

    public Lookup find(String name) {
        Object value = get(name, ABSENT);
        return new Lookup(value != ABSENT, value == ABSENT ? null : value);
    }

    private static final Object ABSENT = new Object();

    /** Returns the value bound to {@code name}, or {@code absent} when no layer defines it; never allocates. */
    public Object get(String name, Object absent) {
        for (int index = size - 1; index >= 0; index--) {
            Object value = layers[index].get(name, ABSENT);
            if (value != ABSENT) return value;
        }
        if (overlay != null) {
            Object value = overlay.get(name);
            if (value != null || overlay.containsKey(name)) return value;
        }
        Object value = base.get(name);
        return value != null || base.containsKey(name) ? value : absent;
    }

    public void find(String name, LookupState result) {
        result.found = false;
        result.value = null;
        for (int index = size - 1; index >= 0; index--) {
            if (layers[index].lookup(name, result)) {
                return;
            }
        }
        if (overlay != null && lookup(overlay, name, result)) {
            return;
        }
        lookup(base, name, result);
    }

    private static boolean lookup(Map<String, Object> values, String name, LookupState result) {
        Object value = values.get(name);
        if (value != null || values.containsKey(name)) {
            result.found = true;
            result.value = value;
            return true;
        }
        return false;
    }

    public Scope push(Map<String, ?> values) {
        Objects.requireNonNull(values, "values");
        Map<String, Object> copy = new LinkedHashMap<>();
        values.forEach((key, value) -> copy.put(Objects.requireNonNull(key, "name"), value));
        pushLayer(new MapLayer(java.util.Collections.unmodifiableMap(copy)));
        return this::pop;
    }

    /** Pushes a map this frame takes ownership of, which must not be modified afterwards. */
    Scope pushOwned(Map<String, Object> values) {
        pushLayer(new MapLayer(values));
        return this::pop;
    }

    public IterationScope pushIteration(String itemName, String stateName) {
        IterationLayer layer = new IterationLayer(
                Objects.requireNonNull(itemName, "itemName"), Objects.requireNonNull(stateName, "stateName"));
        pushLayer(layer);
        return new IterationScope(layer);
    }

    private void pushLayer(Layer layer) {
        if (size == layers.length) {
            layers = java.util.Arrays.copyOf(layers, Math.max(4, size * 2));
        }
        layers[size++] = layer;
    }

    int mark() {
        return size;
    }

    /** Drops every layer pushed since {@code mark}. */
    void release(int mark) {
        while (size > mark) {
            layers[--size] = null;
        }
    }

    private void pop() {
        layers[--size] = null;
    }

    private interface Layer {
        /** Fills {@code result} and returns true when this layer defines {@code name}. */
        boolean lookup(String name, LookupState result);

        Object get(String name, Object absent);
    }

    private record MapLayer(Map<String, Object> values) implements Layer {
        @Override
        public Object get(String name, Object absent) {
            Object value = values.get(name);
            return value != null || values.containsKey(name) ? value : absent;
        }

        @Override
        public boolean lookup(String name, LookupState result) {
            Object value = values.get(name);
            if (value != null || values.containsKey(name)) {
                result.found = true;
                result.value = value;
                return true;
            }
            return false;
        }
    }

    private static final class IterationLayer implements Layer {
        private final String itemName;
        private final String stateName;
        private Object item;
        private IterationState state;

        IterationLayer(String itemName, String stateName) {
            this.itemName = itemName;
            this.stateName = stateName;
        }

        @Override
        public Object get(String name, Object absent) {
            if (name.equals(stateName)) return state;
            return name.equals(itemName) ? item : absent;
        }

        @Override
        public boolean lookup(String name, LookupState result) {
            if (name.equals(stateName)) {
                result.found = true;
                result.value = state;
                return true;
            }
            if (name.equals(itemName)) {
                result.found = true;
                result.value = item;
                return true;
            }
            return false;
        }
    }

    public final class IterationScope implements Scope {
        private final IterationLayer layer;

        private IterationScope(IterationLayer layer) {
            this.layer = layer;
        }

        public void set(Object item, IterationState state) {
            layer.item = item;
            layer.state = state;
        }

        @Override
        public void close() {
            pop();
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
