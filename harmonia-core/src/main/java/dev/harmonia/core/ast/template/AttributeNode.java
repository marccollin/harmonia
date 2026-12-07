package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceSpan;
import java.util.Objects;

/** Parsed HTML attribute retaining its original value, quoting, and source locations. */
public record AttributeNode(String name, String value, char quote, SourceSpan span, SourceSpan valueSpan) {
    public AttributeNode(String name, String value, char quote, SourceSpan span) {
        this(name, value, quote, span, span);
    }

    public AttributeNode {
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(value, "value");
        Objects.requireNonNull(span, "span");
        Objects.requireNonNull(valueSpan, "valueSpan");
        if (quote != 0 && quote != '\'' && quote != '"') {
            throw new IllegalArgumentException("quote must be absent, single, or double");
        }
    }
}
