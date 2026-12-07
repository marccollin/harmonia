package dev.harmonia.core.parser.expression;

import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.source.SourceSpan;

/** Reports an invalid template expression and its source location. */
public final class ExpressionParseException extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;
    private final SourceSpan span;

    public ExpressionParseException(String message, SourceSpan span) {
        super(span.resourcePath() + ":" + span.startLine() + ":" + span.startColumn() + ": " + message);
        this.span = span;
    }

    public DiagnosticCode code() {
        return DiagnosticCode.EXPRESSION_SYNTAX;
    }

    public SourceSpan span() {
        return span;
    }
}
