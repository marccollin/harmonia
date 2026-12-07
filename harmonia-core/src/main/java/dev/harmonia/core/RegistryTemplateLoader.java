package dev.harmonia.core;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;

/** Loads only the template paths explicitly declared by a generated registry. */
public final class RegistryTemplateLoader {
    private RegistryTemplateLoader() {}

    /**
     * Reads the registry's classpath resources as UTF-8 source templates.
     *
     * @throws IllegalStateException if a declared resource is missing or cannot be read
     */
    public static Map<String, SourceResource> load(ComponentRegistry registry, ClassLoader classLoader) {
        Objects.requireNonNull(registry, "registry");
        Objects.requireNonNull(classLoader, "classLoader");
        Map<String, SourceResource> resources = new LinkedHashMap<>();
        for (String path : registry.templateResources()) {
            resources.put(path, read(path, classLoader));
        }
        return Map.copyOf(resources);
    }

    private static SourceResource read(String path, ClassLoader classLoader) {
        try (InputStream stream = classLoader.getResourceAsStream(path)) {
            if (stream == null) {
                throw new IllegalStateException("Generated registry template resource is missing: " + path);
            }
            return SourceResource.of(path, new String(stream.readAllBytes(), StandardCharsets.UTF_8),
                    ResourceOrigin.APPLICATION, null);
        } catch (IOException exception) {
            throw new IllegalStateException("Cannot read generated registry template resource: " + path, exception);
        }
    }
}
