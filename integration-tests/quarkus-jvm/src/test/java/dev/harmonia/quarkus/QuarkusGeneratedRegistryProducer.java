package dev.harmonia.quarkus;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.testkit.framework.FrameworkConformance;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Singleton;

@Singleton
public class QuarkusGeneratedRegistryProducer {
    @Produces
    @Singleton
    ComponentRegistry generatedApplicationRegistry() {
        return FrameworkConformance.applicationRegistry("views/greeting.html");
    }
}
