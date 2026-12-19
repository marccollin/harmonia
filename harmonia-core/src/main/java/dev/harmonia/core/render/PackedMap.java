package dev.harmonia.core.render;

import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * A read-only map over parallel key and value arrays, in insertion order, for the few entries of one
 * component call. It allocates far less than a hash map; lookups scan the keys, which are the attribute
 * and slot names of the call site and so are almost always the very same instances.
 */
final class PackedMap<V> extends AbstractMap<String, V> {
    private final String[] keys;
    private final Object[] values;
    private final int size;

    /**
     * Never writes to the arrays, so a call site may share {@code keys}; {@code values} must not change
     * afterwards. The first {@code size} keys must be distinct and non-null.
     */
    PackedMap(String[] keys, Object[] values, int size) {
        this.keys = keys;
        this.values = values;
        this.size = size;
    }

    private int indexOf(Object key) {
        for (int index = 0; index < size; index++) {
            if (keys[index] == key) return index;
        }
        if (key instanceof String text) {
            for (int index = 0; index < size; index++) {
                if (keys[index].equals(text)) return index;
            }
        }
        return -1;
    }

    @Override
    public int size() {
        return size;
    }

    @Override
    public boolean containsKey(Object key) {
        return indexOf(key) >= 0;
    }

    @Override
    @SuppressWarnings("unchecked")
    public V get(Object key) {
        int index = indexOf(key);
        return index < 0 ? null : (V) values[index];
    }

    @Override
    public Set<Entry<String, V>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public int size() {
                return size;
            }

            @Override
            public Iterator<Entry<String, V>> iterator() {
                return new Iterator<>() {
                    private int next;

                    @Override
                    public boolean hasNext() {
                        return next < size;
                    }

                    @Override
                    @SuppressWarnings("unchecked")
                    public Entry<String, V> next() {
                        if (next >= size) throw new NoSuchElementException();
                        int index = next++;
                        return new SimpleImmutableEntry<>(keys[index], (V) values[index]);
                    }
                };
            }
        };
    }
}
