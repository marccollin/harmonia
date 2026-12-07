package dev.harmonia.core.source;

import java.util.Objects;

/** Source range with one-based line/column coordinates and zero-based character offsets. */
public record SourceSpan(
        String resourcePath,
        int startOffset,
        int endOffset,
        int startLine,
        int startColumn,
        int endLine,
        int endColumn) {

    public SourceSpan {
        Objects.requireNonNull(resourcePath, "resourcePath");
        if (startOffset < 0 || endOffset < startOffset) {
            throw new IllegalArgumentException("offsets must be zero-based and ordered");
        }
        if (startLine < 1 || startColumn < 1 || endLine < 1 || endColumn < 1) {
            throw new IllegalArgumentException("line and column values must be one-based");
        }
        if (endLine < startLine || (endLine == startLine && endColumn < startColumn)) {
            throw new IllegalArgumentException("end location must not precede start location");
        }
    }
}
