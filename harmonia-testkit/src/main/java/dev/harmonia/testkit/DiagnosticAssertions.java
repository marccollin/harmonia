package dev.harmonia.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;

public final class DiagnosticAssertions {
    private DiagnosticAssertions() {
    }

    public static void assertDiagnostic(
            ValidationDiagnostic diagnostic,
            DiagnosticCode code,
            String resourcePath,
            int line) {
        assertNotNull(diagnostic);
        assertEquals(code, diagnostic.code());
        assertEquals(resourcePath, diagnostic.span().resourcePath());
        assertEquals(line, diagnostic.span().startLine());
    }
}
