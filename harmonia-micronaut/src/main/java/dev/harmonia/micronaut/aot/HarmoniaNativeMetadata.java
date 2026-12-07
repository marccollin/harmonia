package dev.harmonia.micronaut.aot;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import java.util.List;
import java.util.Objects;
import java.util.TreeSet;
import java.util.stream.Collectors;

/** Supplies exact generated-registry resource paths to Micronaut AOT metadata generation. */
public final class HarmoniaNativeMetadata {
    private HarmoniaNativeMetadata() {}

    public static List<String> resources(ComponentRegistry applicationRegistry) {
        return List.copyOf(Objects.requireNonNull(applicationRegistry, "applicationRegistry").templateResources());
    }

    public static List<String> resources(Iterable<? extends ComponentRegistryProvider> providers) {
        Objects.requireNonNull(providers, "providers");
        TreeSet<String> resources = new TreeSet<>();
        for (ComponentRegistryProvider provider : providers) {
            resources.addAll(Objects.requireNonNull(provider, "provider").registry().templateResources());
        }
        return List.copyOf(resources);
    }

    public static String resourceConfiguration(ComponentRegistry applicationRegistry) {
        return resourceConfiguration(resources(applicationRegistry));
    }

    public static String resourceConfiguration(Iterable<? extends ComponentRegistryProvider> providers) {
        return resourceConfiguration(resources(providers));
    }

    private static String resourceConfiguration(List<String> resources) {
        String includes = resources.stream()
                .map(HarmoniaNativeMetadata::nativeImagePattern)
                .collect(Collectors.joining(","));
        return "{\"resources\":{\"includes\":[" + includes + "]}}" + System.lineSeparator();
    }

    private static String nativeImagePattern(String resource) {
        return "{\"pattern\":\"\\\\Q" + resource.replace("\\", "\\\\").replace("\"", "\\\"") + "\\\\E\"}";
    }
}
