package dev.harmonia.micronaut;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.micronaut.dev.HarmoniaDevMode;
import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import io.micronaut.context.annotation.Requires;
import jakarta.inject.Singleton;

@Factory
@Requires(property = "harmonia.enabled", notEquals = "false", defaultValue = "true")
public class HarmoniaFactory {
    @Bean
    @Singleton
    @Requires(beans = ComponentRegistry.class)
    TemplateEngine harmoniaTemplateEngine(ComponentRegistry applicationRegistry, HarmoniaConfiguration configuration) {
        HarmoniaDevMode devMode = new HarmoniaDevMode(applicationRegistry,
                Thread.currentThread().getContextClassLoader());
        return configuration.isDevelopment() ? devMode : devMode.currentEngine();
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
