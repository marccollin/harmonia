package dev.harmonia.core.render;

import dev.harmonia.api.registry.CompiledTemplate;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import java.io.IOException;
import java.util.Map;

/** Base class of the renderers generated at build time; generated code overrides {@link #render}. */
public abstract class CompiledProgram implements CompiledTemplate {
    /** Number of instructions of the source program, counted in pre-order; checked when binding. */
    public abstract int siteCount();

    /** Writes the template; {@code runtime} resolves the sites that are not inlined. */
    protected abstract void render(
            CompiledRuntime runtime, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots) throws IOException;

    /** Number of slot-content fragments generated as separate methods. */
    public int fragmentCount() {
        return 0;
    }

    /** Site of the first instruction of fragment {@code index}. */
    public int fragmentSite(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    /** Number of instructions in the list rendered by fragment {@code index}. */
    public int fragmentLength(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    /** Writes fragment {@code index}. */
    protected void fragment(
            int index, CompiledRuntime runtime, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots) throws IOException {
        throw new IndexOutOfBoundsException(index);
    }

    final void runFragment(
            int index, CompiledRuntime runtime, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots) throws IOException {
        fragment(index, runtime, frame, context, output, slots);
    }

    final void run(
            CompiledRuntime runtime, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots) throws IOException {
        render(runtime, frame, context, output, slots);
    }
}
