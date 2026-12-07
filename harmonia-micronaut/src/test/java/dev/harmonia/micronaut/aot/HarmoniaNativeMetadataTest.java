package dev.harmonia.micronaut.aot;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.registry.RegistryVersion;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HarmoniaNativeMetadataTest {
    @Test
    void derivesSortedUniqueResourcesFromGeneratedRegistryProviders() {
        ComponentRegistryProvider first = () -> registry("views/b.html", "views/a.html");
        ComponentRegistryProvider second = () -> registry("views/a.html", "views/c.html");

        assertEquals(List.of("views/a.html", "views/b.html", "views/c.html"),
                HarmoniaNativeMetadata.resources(List.of(first, second)));
        assertEquals("{\"resources\":{\"includes\":[{\"pattern\":\"\\\\Qviews/a.html\\\\E\"},"
                        + "{\"pattern\":\"\\\\Qviews/b.html\\\\E\"},{\"pattern\":\"\\\\Qviews/c.html\\\\E\"}]}}\n",
                HarmoniaNativeMetadata.resourceConfiguration(List.of(first, second)));
    }

    private static ComponentRegistry registry(String... resources) {
        return new ComponentRegistry() {
            @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
            @Override public String moduleId() { return "test"; }
            @Override public List<ComponentContract> components() { return List.of(); }
            @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
            @Override public List<String> templateResources() { return List.of(resources); }
        };
    }
}
