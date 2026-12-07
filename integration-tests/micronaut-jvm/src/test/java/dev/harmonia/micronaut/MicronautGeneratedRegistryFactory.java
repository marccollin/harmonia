package dev.harmonia.micronaut;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.testkit.framework.FrameworkConformance;
import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import jakarta.inject.Singleton;

@Factory
public class MicronautGeneratedRegistryFactory {
    @Bean
    @Singleton
    ComponentRegistry generatedApplicationRegistry() {
        return FrameworkConformance.applicationRegistry("views/greeting.html");
    }
}
