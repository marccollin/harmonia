package dev.harmonia.core.diagnostic;

import dev.harmonia.api.render.RenderDiagnostic;
import dev.harmonia.api.render.RenderDiagnosticSink;
import java.util.Objects;
import java.util.function.Consumer;

/** Reports diagnostics after removing configured sensitive values from their messages. */
public final class RedactingDiagnosticSink implements RenderDiagnosticSink {
    private final Consumer<RenderDiagnostic> consumer;

    public RedactingDiagnosticSink(Consumer<RenderDiagnostic> consumer) {
        this.consumer = Objects.requireNonNull(consumer, "consumer");
    }

    @Override
    public void report(RenderDiagnostic diagnostic) {
        Objects.requireNonNull(diagnostic, "diagnostic");
        consumer.accept(new RenderDiagnostic(
                diagnostic.code(),
                diagnostic.message(),
                diagnostic.templatePath(),
                diagnostic.line(),
                diagnostic.column()));
    }
}
