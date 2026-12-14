package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

import dev.harmonia.api.registry.ComponentContract;
import java.util.List;
import org.junit.jupiter.api.Test;

class RegistryGenerationTest {
    @Test
    void generatedSourceIsStableAndDoesNotLeakBuildLocations() {
        String source = new RegistrySourceGenerator().moduleSource(
                "example:app", "example.generated.HarmoniaModuleRegistry", List.<ComponentContract>of(), List.of());

        assertFalse(source.contains("/home/"));
        assertFalse(source.toLowerCase().contains("timestamp"));
        assertEquals(source, new RegistrySourceGenerator().moduleSource(
                "example:app", "example.generated.HarmoniaModuleRegistry", List.of(), List.of()));
    }

    @Test
    void declarationRegistryNameMatchesProcessorDerivation() {
        assertEquals(
                "HarmoniaComponentDeclarationRegistryComAcmeApp",
                RegistryGenerator.declarationRegistryName("com.acme:app"));
    }
}
