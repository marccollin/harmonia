package dev.harmonia.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.spring.HarmoniaAutoConfiguration;
import dev.harmonia.spring.aot.HarmoniaRuntimeHints;
import dev.harmonia.testkit.framework.FrameworkConformance;
import org.junit.jupiter.api.Test;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.context.annotation.ImportRuntimeHints;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SpringNativeReachabilityTest {
    @Test
    void registersAndRendersTheExactGeneratedRegistryResource() {
        ComponentRegistry registry = FrameworkConformance.applicationRegistry("views/native-greeting.html");
        RuntimeHints hints = new RuntimeHints();
        HarmoniaRuntimeHints.register(hints, registry);
        assertTrue(hints.resources().resourcePatternHints()
                .anyMatch(hint -> hint.getIncludes().stream()
                        .anyMatch(pattern -> pattern.getPattern().equals("views/native-greeting.html"))));
        String output = new HarmoniaTemplateEngine(
                dev.harmonia.core.RegistryTemplateLoader.load(registry, getClass().getClassLoader()), registry)
                .renderTemplate("views/native-greeting.html", FrameworkConformance.context("Hello Harmonia"));
        FrameworkConformance.assertGreeting(output);
        assertEquals(1, registry.staticTypes().types().size());
        assertEquals("name", registry.templateEntryPoints().get(0).roots().get(0).name());
    }

    @Test
    void autoConfigurationRegistersHintsFromTheGeneratedRegistryProvider() {
        ImportRuntimeHints importRuntimeHints = HarmoniaAutoConfiguration.class.getAnnotation(ImportRuntimeHints.class);
        assertEquals(HarmoniaRuntimeHints.class, importRuntimeHints.value()[0]);

        RuntimeHints hints = new RuntimeHints();
        new HarmoniaRuntimeHints().registerHints(hints, getClass().getClassLoader());

        assertTrue(hints.resources().resourcePatternHints()
                .anyMatch(hint -> hint.getIncludes().stream()
                        .anyMatch(pattern -> pattern.getPattern().equals("views/native-greeting.html"))));
    }
}
