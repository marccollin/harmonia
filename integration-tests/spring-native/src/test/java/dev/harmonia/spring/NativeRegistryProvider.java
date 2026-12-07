package dev.harmonia.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.testkit.framework.FrameworkConformance;

public final class NativeRegistryProvider implements ComponentRegistryProvider {
    @Override
    public ComponentRegistry registry() {
        return FrameworkConformance.applicationRegistry("views/native-greeting.html");
    }
}
