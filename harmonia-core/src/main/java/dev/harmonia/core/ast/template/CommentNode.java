package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceSpan;
import java.util.Objects;

/** HTML comment retained from a template source. */
public record CommentNode(String text, SourceSpan span) implements TemplateNode {
    public CommentNode {
        Objects.requireNonNull(text, "text");
        Objects.requireNonNull(span, "span");
    }
}
