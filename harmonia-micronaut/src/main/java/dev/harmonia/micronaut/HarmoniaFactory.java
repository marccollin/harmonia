package dev.harmonia.micronaut;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.micronaut.dev.HarmoniaDevMode;
import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;
import java.nio.file.Path;

@Factory
@Requires(property = "harmonia.enabled", notEquals = "false", defaultValue = "true")
public class HarmoniaFactory {
    @Bean
    @Singleton
    @Requires(beans = ComponentRegistry.class)
    TemplateEngine harmoniaTemplateEngine(ComponentRegistry applicationRegistry, HarmoniaConfiguration configuration) {
        ClassLoader classLoader = Thread.currentThread().getContextClassLoader();
        if (!configuration.isDevelopment()) {
            return new HarmoniaDevMode(applicationRegistry, classLoader).currentEngine();
        }
        return new HarmoniaDevMode(applicationRegistry, classLoader,
                configuration.getDevelopmentSources().stream().map(Path::of).toList());
    }

    @Bean
    @Singleton
    HarmoniaFragmentRenderer harmoniaFragmentRenderer(TemplateEngine engine) {
        return new HarmoniaFragmentRenderer(engine);
    }

    @Bean
    @Singleton
    HarmoniaViewRenderer harmoniaViewRenderer(TemplateEngine engine, ComponentRegistry applicationRegistry) {
        return new HarmoniaViewRenderer(engine, applicationRegistry);
    }
}
