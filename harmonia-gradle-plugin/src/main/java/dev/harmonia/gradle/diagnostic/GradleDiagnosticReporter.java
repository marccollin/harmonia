package dev.harmonia.gradle.diagnostic;

import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.source.SourceSpan;
import java.util.StringJoiner;

/** Formats only source and contract metadata, never rendered model values. */
public final class GradleDiagnosticReporter {
    public String format(ValidationDiagnostic diagnostic) {
        SourceSpan span = diagnostic.span();
        StringBuilder result = new StringBuilder()
                .append(diagnostic.code()).append(": ")
                .append(span.resourcePath()).append(':').append(span.startLine()).append(':').append(span.startColumn())
                .append(": ").append(diagnostic.message());
        diagnostic.componentName().ifPresent(component -> result.append(" [component=").append(component).append(']'));
        diagnostic.subjectName().ifPresent(subject -> result.append(" [subject=").append(subject).append(']'));
        diagnostic.targetType().ifPresent(type -> result.append(" [target=").append(type).append(']'));
        diagnostic.expectedType().ifPresent(type -> result.append(" [expected=").append(type).append(']'));
        diagnostic.actualType().ifPresent(type -> result.append(" [actual=").append(type).append(']'));
        if (!diagnostic.relatedSpans().isEmpty()) {
            StringJoiner locations = new StringJoiner(", ");
            for (SourceSpan related : diagnostic.relatedSpans()) {
                locations.add(related.resourcePath() + ":" + related.startLine() + ":" + related.startColumn());
            }
            result.append(" [related=").append(locations).append(']');
        }
        return result.toString();
    }
}
