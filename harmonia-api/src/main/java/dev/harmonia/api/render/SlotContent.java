package dev.harmonia.api.render;

import java.io.IOException;

/** Writes caller-provided markup into a component slot. */
@FunctionalInterface
public interface SlotContent {
    /** Writes this slot's content to {@code output}. */
    void render(Appendable output) throws IOException;
}
