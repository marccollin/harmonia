package dev.harmonia.processor;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.Map;
import org.junit.jupiter.api.Test;

class DeclarationRegistryNameTest {
    @Test
    void derivesNameFromModuleIdWhenNoExplicitName() {
        assertEquals(
                "HarmoniaComponentDeclarationRegistryComAcmeApp",
                HarmoniaProcessor.declarationRegistryName(Map.of("harmonia.moduleId", "com.acme:app")));
    }

    @Test
    void explicitNameWinsAndLegacyDefaultRemainsWithoutModuleId() {
        assertEquals("Custom", HarmoniaProcessor.declarationRegistryName(
                Map.of("harmonia.moduleId", "com.acme:app", "harmonia.declarationRegistryName", "Custom")));
        assertEquals("HarmoniaComponentDeclarationRegistry", HarmoniaProcessor.declarationRegistryName(Map.of()));
    }
}
