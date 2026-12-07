package dev.harmonia.spring;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import java.util.List;
import java.util.Optional;
import org.springframework.boot.WebApplicationType;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class SpringNativeApplication {
    public static void main(String[] arguments) {
        try (var context = new SpringApplicationBuilder(SpringNativeApplication.class)
                .web(WebApplicationType.NONE)
                .run(arguments)) {
            String rendered = context.getBean(TemplateEngine.class).renderTemplate(
                    "views/native-greeting.html", RenderContext.strict(java.util.Map.of("name", "Hello Harmonia")));
            if (!rendered.contains("Hello Harmonia")) throw new IllegalStateException("Spring native rendering failed");
            System.out.println(rendered);
        }
    }

    @Bean
    ComponentRegistry generatedApplicationRegistry() {
        return GeneratedApplicationRegistry.INSTANCE;
    }

    public static final class GeneratedApplicationRegistry implements ComponentRegistry {
        static final GeneratedApplicationRegistry INSTANCE = new GeneratedApplicationRegistry();

        @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
        @Override public String moduleId() { return "spring-native"; }
        @Override public List<ComponentContract> components() { return List.of(); }
        @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
        @Override public List<String> templateResources() { return List.of("views/native-greeting.html"); }
    }

    public static final class GeneratedApplicationRegistryProvider implements ComponentRegistryProvider {
        @Override public ComponentRegistry registry() { return GeneratedApplicationRegistry.INSTANCE; }
    }
}
