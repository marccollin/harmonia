package dev.harmonia.core.render;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Holds the root model and nested local scopes for one rendering invocation. */
public final class RenderFrame {
    private Layer[] layers = new Layer[8];
    private int size;

    public RenderFrame(Map<String, Object> variables) {
        pushLayer(new MapLayer(java.util.Collections.unmodifiableMap(new LinkedHashMap<>(variables))));
    }

    private RenderFrame() {}

    /** Stacks {@code overlay} over {@code base} without copying; neither map may be modified afterwards. */
    static RenderFrame layered(Map<String, Object> base, Map<String, Object> overlay) {
        RenderFrame frame = new RenderFrame();
        frame.layers = new Layer[4];
        frame.pushLayer(new MapLayer(base));
        if (!overlay.isEmpty() && overlay != base) {
            frame.pushLayer(new MapLayer(overlay));
        }
        return frame;
    }

    public Lookup find(String name) {
        LookupState state = new LookupState();
        find(name, state);
        return new Lookup(state.found, state.value);
    }

    public void find(String name, LookupState result) {
        result.found = false;
        result.value = null;
        for (int index = size - 1; index >= 0; index--) {
            if (layers[index].lookup(name, result)) {
                return;
            }
        }
    }

    public Scope push(Map<String, ?> values) {
        Objects.requireNonNull(values, "values");
        Map<String, Object> copy = new LinkedHashMap<>();
        values.forEach((key, value) -> copy.put(Objects.requireNonNull(key, "name"), value));
        pushLayer(new MapLayer(java.util.Collections.unmodifiableMap(copy)));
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
            layers = java.util.Arrays.copyOf(layers, size * 2);
        }
        layers[size++] = layer;
    }

    private void pop() {
        layers[--size] = null;
    }

    private interface Layer {
        /** Fills {@code result} and returns true when this layer defines {@code name}. */
        boolean lookup(String name, LookupState result);
    }

    private record MapLayer(Map<String, Object> values) implements Layer {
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
