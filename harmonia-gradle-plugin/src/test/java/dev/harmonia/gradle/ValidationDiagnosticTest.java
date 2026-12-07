package dev.harmonia.gradle;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.source.SourceSpan;
import dev.harmonia.gradle.diagnostic.GradleDiagnosticReporter;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class ValidationDiagnosticTest {
    @Test
    void rendersLocationComponentSubjectAndRelatedCycleLocationsWithoutValues() {
        var source = new SourceSpan("templates/page.html", 0, 1, 2, 3, 2, 4);
        var related = new SourceSpan("templates/card.html", 4, 5, 6, 7, 6, 8);
        var diagnostic = new ValidationDiagnostic(
                DiagnosticCode.COMPONENT_CYCLE, dev.harmonia.core.diagnostic.DiagnosticSeverity.ERROR,
                "cycle", source, Optional.of("card"), Optional.of("title"), java.util.List.of(related));

        String rendered = new GradleDiagnosticReporter().format(diagnostic);

        assertTrue(rendered.contains("templates/page.html:2:3"));
        assertTrue(rendered.contains("component=card"));
        assertTrue(rendered.contains("subject=title"));
        assertTrue(rendered.contains("templates/card.html:6:7"));
        assertTrue(!rendered.contains("secret-value"));
    }
}
