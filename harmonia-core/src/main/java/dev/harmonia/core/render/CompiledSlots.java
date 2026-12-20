package dev.harmonia.core.render;

import dev.harmonia.api.render.SlotContent;
import java.io.IOException;
import java.util.AbstractMap;
import java.util.AbstractSet;
import java.util.Iterator;
import java.util.Map;
import java.util.NoSuchElementException;
import java.util.Set;

/**
 * The slot contents of one direct call between generated renderers: one object holds the caller's state, and
 * each slot is a generated fragment of the caller, by index. A generated component renders a slot with
 * {@link #render(Map, String, Appendable)}, which creates nothing; the map view, used when a slot is resolved by
 * the runtime, creates the {@link SlotContent} it returns.
 */
public abstract class CompiledSlots extends AbstractMap<String, SlotContent> {
    private final String[] names;
    private final int[] fragments;

    /**
     * @param names     the slot names, without duplicates
     * @param fragments for each name, the index of the caller's fragment rendering it, or -1 for empty content
     */
    protected CompiledSlots(String[] names, int[] fragments) {
        this.names = names;
        this.fragments = fragments;
    }

    /** Renders the caller's fragment {@code fragment} with the state of the call. */
    protected abstract void renderFragment(int fragment, Appendable out) throws IOException;

    /**
     * Renders slot {@code name} of {@code slots} when they are the slots of a direct call that holds it.
     *
     * @return false when {@code slots} are other slots or do not hold {@code name}; nothing is written then
     */
    public static boolean render(Map<String, SlotContent> slots, String name, Appendable out) throws IOException {
        if (slots instanceof CompiledSlots compiled) {
            int index = compiled.indexOf(name);
            if (index >= 0) {
                compiled.renderSlot(index, out);
                return true;
            }
        }
        return false;
    }

    private int indexOf(Object name) {
        for (int index = 0; index < names.length; index++) {
            if (names[index].equals(name)) {
                return index;
            }
        }
        return -1;
    }

    private void renderSlot(int index, Appendable out) throws IOException {
        int fragment = fragments[index];
        if (fragment >= 0) {
            renderFragment(fragment, out);
        }
    }

    @Override
    public SlotContent get(Object name) {
        int index = indexOf(name);
        return index < 0 ? null : output -> renderSlot(index, output);
    }

    @Override
    public boolean containsKey(Object name) {
        return indexOf(name) >= 0;
    }

    @Override
    public int size() {
        return names.length;
    }

    @Override
    public Set<Entry<String, SlotContent>> entrySet() {
        return new AbstractSet<>() {
            @Override
            public Iterator<Entry<String, SlotContent>> iterator() {
                return new Iterator<>() {
                    private int next;

                    @Override
                    public boolean hasNext() {
                        return next < names.length;
                    }

                    @Override
                    public Entry<String, SlotContent> next() {
                        if (next >= names.length) {
                            throw new NoSuchElementException();
                        }
                        int index = next++;
                        return new SimpleImmutableEntry<>(names[index], output -> renderSlot(index, output));
                    }
                };
            }

            @Override
            public int size() {
                return names.length;
            }
        };
    }
}
