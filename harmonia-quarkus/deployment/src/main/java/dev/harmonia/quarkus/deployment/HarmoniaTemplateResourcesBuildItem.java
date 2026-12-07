package dev.harmonia.quarkus.deployment;

import io.quarkus.builder.item.SimpleBuildItem;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * Produced by generated application-registry integration with the exact paths in that registry.
 */
public final class HarmoniaTemplateResourcesBuildItem extends SimpleBuildItem {
    private final List<String> resources;

    public HarmoniaTemplateResourcesBuildItem(List<String> resources) {
        this.resources = List.copyOf(Objects.requireNonNull(resources, "resources"));
        if (resources.stream().anyMatch(path -> path == null || path.isBlank() || path.startsWith("/")
                || path.contains("..")) || Set.copyOf(resources).size() != resources.size()) {
            throw new IllegalArgumentException("Generated registry template resources must be unique safe paths");
        }
    }

    public List<String> resources() {
        return resources;
    }
}
