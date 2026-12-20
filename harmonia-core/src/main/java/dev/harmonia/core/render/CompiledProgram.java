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

    /** Number of components this renderer calls directly; the engine links them when it binds renderers. */
    public int calleeCount() {
        return 0;
    }

    /** Name of the component called directly through callee {@code index}. */
    public String calleeName(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    /** Generated class expected to render callee {@code index}. */
    public String calleeClass(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    /** {@link CompiledCalls#fingerprint} of the contract callee {@code index} was generated against. */
    public String calleeFingerprint(int index) {
        throw new IndexOutOfBoundsException(index);
    }

    /**
     * For a component's renderer, the names of the parameters its {@code direct} entry point takes, in the order
     * it reads their values; null for a renderer without one.
     */
    public java.util.List<String> directParameters() {
        return null;
    }

    /** The parameter order callee {@code index} was called with: what its {@link #directParameters} must be. */
    public java.util.List<String> calleeParameters(int index) {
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
