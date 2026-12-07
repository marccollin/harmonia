package dev.harmonia.api.render;

/** Receives non-fatal diagnostics produced during rendering. */
@FunctionalInterface
public interface RenderDiagnosticSink {
    /** Sink that discards diagnostics. */
    RenderDiagnosticSink NO_OP = diagnostic -> {
    };

    /** Reports a diagnostic. */
    void report(RenderDiagnostic diagnostic);
}
