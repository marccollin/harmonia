package dev.harmonia.micronaut;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.micronaut.aot.HarmoniaNativeMetadata;
import dev.harmonia.testkit.framework.FrameworkConformance;
import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MicronautNativeReachabilityTest {
    @Test
    void emitsAndRendersTheExactGeneratedRegistryResource() throws Exception {
        ComponentRegistry registry = FrameworkConformance.applicationRegistry("views/native-greeting.html");
        assertEquals(java.util.List.of("views/native-greeting.html"), HarmoniaNativeMetadata.resources(registry));
        assertEquals(1, registry.staticTypes().types().size());
        assertEquals("name", registry.templateEntryPoints().get(0).roots().get(0).name());
        assertEquals("{\"resources\":{\"includes\":[{\"pattern\":\"\\\\Qviews/native-greeting.html\\\\E\"}]}}\n",
                HarmoniaNativeMetadata.resourceConfiguration(registry));
        assertEquals("{\"resources\":{\"includes\":[{\"pattern\":\"\\\\Qviews/native-greeting.html\\\\E\"}]}}\n",
                Files.readString(Path.of(System.getProperty("harmonia.native.metadata"))));
        String output = new HarmoniaTemplateEngine(
                dev.harmonia.core.RegistryTemplateLoader.load(registry, getClass().getClassLoader()), registry)
                .renderTemplate("views/native-greeting.html", FrameworkConformance.context("Hello Harmonia"));
        FrameworkConformance.assertGreeting(output);
    }
}
