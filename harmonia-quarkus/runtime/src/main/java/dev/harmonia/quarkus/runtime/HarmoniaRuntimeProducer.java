package dev.harmonia.quarkus.runtime;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import io.quarkus.arc.DefaultBean;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;
import org.eclipse.microprofile.config.inject.ConfigProperty;

@Singleton
public final class HarmoniaRuntimeProducer {
    @Produces
    @Singleton
    @DefaultBean
    TemplateEngine createEngine(
            ComponentRegistry applicationRegistry,
            @ConfigProperty(name = "harmonia.development", defaultValue = "false") boolean development) {
        HarmoniaDevMode devMode = new HarmoniaDevMode(applicationRegistry,
                Thread.currentThread().getContextClassLoader());
        return development ? devMode : devMode.currentEngine();
    }
}
