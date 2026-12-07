package dev.harmonia.spring.aot;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import java.util.Objects;
import java.util.ServiceLoader;
import org.springframework.aot.hint.RuntimeHints;
import org.springframework.aot.hint.RuntimeHintsRegistrar;

/**
 * Registers resources declared by generated application registries.
 */
public final class HarmoniaRuntimeHints implements RuntimeHintsRegistrar {
    @Override
    public void registerHints(RuntimeHints hints, ClassLoader classLoader) {
        ServiceLoader.load(ComponentRegistryProvider.class, classLoader)
                .stream()
                .map(ServiceLoader.Provider::get)
                .map(ComponentRegistryProvider::registry)
                .forEach(registry -> register(hints, registry));
    }

    public static void register(RuntimeHints hints, ComponentRegistry applicationRegistry) {
        Objects.requireNonNull(hints, "hints");
        Objects.requireNonNull(applicationRegistry, "applicationRegistry");
        applicationRegistry.templateResources().forEach(hints.resources()::registerPattern);
    }
}
