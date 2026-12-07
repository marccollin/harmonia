package dev.harmonia.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.gradle.registry.GenerateHarmoniaRegistrySources;
import dev.harmonia.gradle.registry.RegistrySourceGenerator;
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
    void generationTaskIsExplicitlyCacheable() {
        assertTrue(GenerateHarmoniaRegistrySources.class.isAnnotationPresent(org.gradle.api.tasks.CacheableTask.class));
    }
}
