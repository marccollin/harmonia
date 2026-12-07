package dev.harmonia.quarkus;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import io.quarkus.runtime.Quarkus;
import io.quarkus.runtime.QuarkusApplication;
import io.quarkus.runtime.annotations.QuarkusMain;
import jakarta.enterprise.inject.Produces;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import java.util.List;
import java.util.Optional;

@QuarkusMain
public class QuarkusNativeApplication implements QuarkusApplication {
    @Inject
    TemplateEngine engine;

    public static void main(String[] arguments) {
        Quarkus.run(QuarkusNativeApplication.class, arguments);
    }

    @Override
    public int run(String... arguments) {
        String rendered = engine.renderTemplate(
                "views/native-greeting.html", RenderContext.strict(java.util.Map.of("name", "Hello Harmonia")));
        if (!rendered.contains("Hello Harmonia")) throw new IllegalStateException("Quarkus native rendering failed");
        System.out.println(rendered);
        return 0;
    }

    @Singleton
    public static class Registry {
        @Produces
        @Singleton
        ComponentRegistry generatedApplicationRegistry() {
            return GeneratedApplicationRegistry.INSTANCE;
        }
    }

    public static final class GeneratedApplicationRegistry implements ComponentRegistry {
        static final GeneratedApplicationRegistry INSTANCE = new GeneratedApplicationRegistry();

        @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
        @Override public String moduleId() { return "quarkus-native"; }
        @Override public List<ComponentContract> components() { return List.of(); }
        @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
        @Override public List<String> templateResources() { return List.of("views/native-greeting.html"); }
    }

    public static final class GeneratedApplicationRegistryProvider implements ComponentRegistryProvider {
        @Override public ComponentRegistry registry() { return GeneratedApplicationRegistry.INSTANCE; }
    }
}
