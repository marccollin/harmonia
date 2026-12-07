package dev.harmonia.core.validation;

import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import java.util.List;

/** Validation diagnostics and coverage details for a set of templates. */
public record TemplateValidationResult(
        List<ValidationDiagnostic> diagnostics,
        ValidationCoverage coverage) {
    public TemplateValidationResult {
        diagnostics = List.copyOf(diagnostics);
    }
}
