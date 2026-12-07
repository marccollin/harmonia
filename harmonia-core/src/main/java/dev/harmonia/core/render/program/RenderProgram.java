package dev.harmonia.core.render.program;

import dev.harmonia.core.ast.template.Template;
import java.util.List;
import java.util.Objects;

/** Immutable executable representation of a parsed template. */
public record RenderProgram(Template template, List<RenderInstruction> instructions) {
    public RenderProgram {
        Objects.requireNonNull(template, "template");
        instructions = List.copyOf(instructions);
    }
}
