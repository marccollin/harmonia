package dev.harmonia.samples.micronaut;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import java.util.List;

public final class GeneratedApplicationRegistry implements ComponentRegistry {
    public static final GeneratedApplicationRegistry INSTANCE = new GeneratedApplicationRegistry();

    private GeneratedApplicationRegistry() {}

    @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
    @Override public String moduleId() { return "dev.harmonia:micronaut-sample"; }
    @Override public List<ComponentContract> components() { return List.of(); }
    @Override public ModelAccessorRegistry accessors() { return type -> java.util.Optional.empty(); }
    @Override public List<String> templateResources() {
        return List.of("views/dashboard.html", "views/orders.html");
    }
}
