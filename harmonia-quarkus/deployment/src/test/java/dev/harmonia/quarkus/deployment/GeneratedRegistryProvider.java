package dev.harmonia.quarkus.deployment;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.testkit.framework.FrameworkConformance;

public final class GeneratedRegistryProvider implements ComponentRegistryProvider {
    @Override
    public ComponentRegistry registry() {
        return FrameworkConformance.applicationRegistry("views/quarkus-native.html");
    }
}
