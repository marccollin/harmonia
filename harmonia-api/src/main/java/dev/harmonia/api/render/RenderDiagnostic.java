package dev.harmonia.api.render;

import java.util.Objects;

/** A problem encountered while rendering, located in its source template. */
public record RenderDiagnostic(
        String code,
        String message,
        String templatePath,
        int line,
        int column) {

    public RenderDiagnostic {
        Objects.requireNonNull(code, "code");
        Objects.requireNonNull(message, "message");
        Objects.requireNonNull(templatePath, "templatePath");
        if (line < 1 || column < 1) {
            throw new IllegalArgumentException("line and column must be one-based");
        }
    }
}
