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

    /** Pushes one layer for the bindings of a {@code comp:with}; each becomes visible once {@code set}. */
    WithScope pushWith(String[] names) {
        WithLayer layer = new WithLayer(names);
        pushLayer(layer);
        return new WithScope(layer);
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

    private static final class WithLayer implements Layer {
        private final String[] names;
        private final Object[] values;
        private int count;

        WithLayer(String[] names) {
            this.names = names;
            this.values = new Object[names.length];
        }

        @Override
        public Object get(String name, Object absent) {
            for (int index = count - 1; index >= 0; index--) {
                if (names[index].equals(name)) return values[index];
            }
            return absent;
        }

        @Override
        public boolean lookup(String name, LookupState result) {
            for (int index = count - 1; index >= 0; index--) {
                if (names[index].equals(name)) {
                    result.found = true;
                    result.value = values[index];
                    return true;
                }
            }
            return false;
        }
    }

    public final class WithScope implements Scope {
        private final WithLayer layer;

        private WithScope(WithLayer layer) {
            this.layer = layer;
        }

        /** Binds the {@code index}-th name; the bindings before it are already visible. */
        public void set(int index, Object value) {
            layer.values[index] = value;
            layer.count = index + 1;
        }

        @Override
        public void close() {
            pop();
        }
    }

    /** One loop iteration; its {@link IterationState} is only built when a lookup asks for it. */
    private static final class IterationLayer implements Layer {
        private final String itemName;
        private final String stateName;
        /** Names are interned, so a name that is the item name by identity is it, unless the state shares it. */
        private final boolean distinct;
        private Object item;
        private IterationState state;
        private int index;
        private int count;

        IterationLayer(String itemName, String stateName) {
            this.itemName = itemName;
            this.stateName = stateName;
            this.distinct = !itemName.equals(stateName);
        }

        private IterationState state() {
            IterationState current = state;
            if (current == null && count > 0) {
                current = IterationState.at(index, count);
                state = current;
            }
            return current;
        }

        @Override
        public Object get(String name, Object absent) {
            if (name == itemName && distinct) return item;
            if (name.equals(stateName)) return state();
            return name.equals(itemName) ? item : absent;
        }

        @Override
        public boolean lookup(String name, LookupState result) {
            if (name == itemName && distinct) {
                result.found = true;
                result.value = item;
                return true;
            }
            if (name.equals(stateName)) {
                result.found = true;
                result.value = state();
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
            layer.count = 0;
        }

        /** Sets the current item; its state, for position {@code index} of {@code count}, is built when read. */
        public void set(Object item, int index, int count) {
            layer.item = item;
            layer.state = null;
            layer.index = index;
            layer.count = count;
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
