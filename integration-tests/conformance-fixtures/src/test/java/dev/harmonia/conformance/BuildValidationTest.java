package dev.harmonia.conformance;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.gradle.registry.RegistrySourceGenerator;
import java.util.List;
import org.junit.jupiter.api.Test;

class BuildValidationTest {
    @Test
    void applicationRegistryUsesOnlyDirectModuleReferencesAtRuntime() {
        String source = new RegistrySourceGenerator().applicationSource(
                "example:app",
                "example.generated.HarmoniaApplicationRegistry",
                List.of("example.generated.HarmoniaLibraryModuleRegistry"));

        assertTrue(source.contains("new example.generated.HarmoniaLibraryModuleRegistry()"));
        assertFalse(source.contains("ServiceLoader"));
        assertFalse(source.contains("Class.forName"));
        assertFalse(source.contains("reflect"));
    }
}
