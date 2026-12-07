package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceSpan;
import java.util.List;
import java.util.Objects;

/** Parsed element with immutable attributes and child nodes. */
public record ElementNode(
        String name,
        List<AttributeNode> attributes,
        List<TemplateNode> children,
        boolean voidElement,
        SourceSpan span) implements TemplateNode {
    public ElementNode {
        Objects.requireNonNull(name, "name");
        attributes = List.copyOf(attributes);
        children = List.copyOf(children);
        Objects.requireNonNull(span, "span");
    }
}
