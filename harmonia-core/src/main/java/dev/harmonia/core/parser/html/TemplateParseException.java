package dev.harmonia.core.parser.html;

import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.source.SourceSpan;
import java.util.Objects;

/** Reports malformed template syntax with its source location and diagnostic code. */
public final class TemplateParseException extends IllegalArgumentException {
    private static final long serialVersionUID = 1L;
    private final DiagnosticCode code;
    private final SourceSpan span;

    public TemplateParseException(DiagnosticCode code, String message, SourceSpan span) {
        super(format(message, span));
        this.code = Objects.requireNonNull(code, "code");
        this.span = Objects.requireNonNull(span, "span");
    }

    public DiagnosticCode code() {
        return code;
    }

    public SourceSpan span() {
        return span;
    }

    private static String format(String message, SourceSpan span) {
        return span.resourcePath() + ":" + span.startLine() + ":" + span.startColumn() + ": " + message;
    }
}
