package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceSpan;
import java.util.Objects;

/** Text content retained from a template source. */
public record TextNode(String text, SourceSpan span) implements TemplateNode {
    public TextNode {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(span, "span");
    }
}
