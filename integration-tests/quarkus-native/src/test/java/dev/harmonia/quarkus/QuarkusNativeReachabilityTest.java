package dev.harmonia.quarkus;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.testkit.framework.FrameworkConformance;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class QuarkusNativeReachabilityTest {
    @Test
    void rendersEveryDirectlyReachableGeneratedRegistryResource() {
        ComponentRegistry registry = FrameworkConformance.applicationRegistry("views/native-greeting.html");
        String output = new HarmoniaTemplateEngine(
                dev.harmonia.core.RegistryTemplateLoader.load(registry, getClass().getClassLoader()), registry)
                .renderTemplate("views/native-greeting.html", FrameworkConformance.context("Hello Harmonia"));
        FrameworkConformance.assertGreeting(output);
        assertEquals(1, registry.staticTypes().types().size());
        assertEquals("name", registry.templateEntryPoints().get(0).roots().get(0).name());
    }
}
