package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceSpan;
import java.util.Objects;

/** Document type declaration retained from a template source. */
public record DoctypeNode(String text, SourceSpan span) implements TemplateNode {
    public DoctypeNode {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(span, "span");
    }
}
