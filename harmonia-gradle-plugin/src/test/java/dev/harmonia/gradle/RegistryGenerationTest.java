package dev.harmonia.gradle;

import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.gradle.registry.GenerateHarmoniaRegistrySources;
import org.junit.jupiter.api.Test;

class RegistryGenerationTest {
    @Test
    void generationTaskIsExplicitlyCacheable() {
        assertTrue(GenerateHarmoniaRegistrySources.class.isAnnotationPresent(org.gradle.api.tasks.CacheableTask.class));
    }
}
