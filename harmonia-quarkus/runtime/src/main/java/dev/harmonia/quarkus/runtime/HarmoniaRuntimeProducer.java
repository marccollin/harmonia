package dev.harmonia.quarkus.runtime;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@Singleton
public final class HarmoniaRuntimeProducer {
    @Produces
    @Singleton
    @DefaultBean
    TemplateEngine createEngine(
            ComponentRegistry applicationRegistry,
            @ConfigProperty(name = "harmonia.development", defaultValue = "false") boolean development,
            @ConfigProperty(name = "harmonia.development-sources") Optional<List<String>> developmentSources) {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (!development) {
            return new HarmoniaDevMode(applicationRegistry, classLoader).currentEngine();
        }
        return new HarmoniaDevMode(applicationRegistry, classLoader,
                developmentSources.orElse(List.of()).stream().map(Path::of).toList());
    }
}
