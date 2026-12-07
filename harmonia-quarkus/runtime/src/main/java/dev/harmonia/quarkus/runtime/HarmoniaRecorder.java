package dev.harmonia.quarkus.runtime;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import io.quarkus.arc.Arc;
import io.quarkus.runtime.annotations.Recorder;
import java.util.function.Supplier;

@Recorder
public class HarmoniaRecorder {
    public Supplier<TemplateEngine> templateEngineSupplier() {
        return () -> {
            var instance = Arc.container().instance(ComponentRegistry.class);
            if (!instance.isAvailable()) {
                throw new IllegalStateException("Harmonia requires the generated application ComponentRegistry CDI bean");
            }
            return createEngine(instance.get());
        };
    }

    public TemplateEngine createEngine(ComponentRegistry applicationRegistry) {
        return new HarmoniaTemplateEngine(
                RegistryTemplateLoader.load(applicationRegistry, Thread.currentThread().getContextClassLoader()),
                applicationRegistry);
    }
}
