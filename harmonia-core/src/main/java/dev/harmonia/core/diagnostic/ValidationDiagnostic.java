package dev.harmonia.core.diagnostic;

import dev.harmonia.core.source.SourceSpan;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** A validation finding with source location and optional component context. */
public record ValidationDiagnostic(
        DiagnosticCode code,
        DiagnosticSeverity severity,
        String message,
        SourceSpan span,
        Optional<String> componentName,
        Optional<String> subjectName,
        List<SourceSpan> relatedSpans,
        Optional<String> targetType,
        Optional<String> expectedType,
        Optional<String> actualType) {

    public ValidationDiagnostic(
            DiagnosticCode code,
            DiagnosticSeverity severity,
            String message,
            SourceSpan span,
            Optional<String> componentName,
            Optional<String> subjectName,
            List<SourceSpan> relatedSpans) {
        this(
                code,
                severity,
                message,
                span,
                componentName,
                subjectName,
                relatedSpans,
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }

    public ValidationDiagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(severity, "severity");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(span, "span");
        Objects.requireNonNull(componentName, "componentName");
        Objects.requireNonNull(subjectName, "subjectName");
        relatedSpans = List.copyOf(relatedSpans);
        Objects.requireNonNull(targetType, "targetType");
        Objects.requireNonNull(expectedType, "expectedType");
        Objects.requireNonNull(actualType, "actualType");
    }

    public static ValidationDiagnostic error(
            DiagnosticCode code,
            String message,
            SourceSpan span,
            String componentName,
            String subjectName) {
        return new ValidationDiagnostic(
                code,
                DiagnosticSeverity.ERROR,
                message,
                span,
                Optional.ofNullable(componentName),
                Optional.ofNullable(subjectName),
                List.of(),
                Optional.empty(),
                Optional.empty(),
                Optional.empty());
    }
}
