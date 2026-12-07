package dev.harmonia.testkit.framework;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import dev.harmonia.api.render.RenderContext;
import java.util.List;
import java.util.Map;

/** Shared framework fixture API; adapters receive this registry directly as an application bean. */
public final class FrameworkConformance {
    private FrameworkConformance() {}

    public static ComponentRegistry applicationRegistry(String... templateResources) {
        List<String> resources = List.of(templateResources);
        return new ComponentRegistry() {
            @Override
            public RegistryVersion version() {
                return new RegistryVersion(1, 1);
            }

            @Override
            public String moduleId() {
                return "dev.harmonia:framework-conformance";
            }

            @Override
            public List<ComponentContract> components() {
                return List.of();
            }

            @Override
            public ModelAccessorRegistry accessors() {
                return type -> java.util.Optional.empty();
            }

            @Override
            public List<String> templateResources() {
                return resources;
            }

            @Override
            public StaticTypeRegistry staticTypes() {
                return StaticTypeRegistry.of(List.of(new StaticTypeContract(
                        GreetingView.class.getName().replace('$', '.'),
                        List.of(new StaticMemberContract(
                                "name",
                                StaticMemberContract.Kind.PROPERTY,
                                List.of(),
                                "java.lang.String")))));
            }

            @Override
            public List<TemplateEntryPointContract> templateEntryPoints() {
                return resources.stream()
                        .map(resource -> new TemplateEntryPointContract(
                                resource,
                                GreetingView.class.getName().replace('$', '.'),
                                List.of(new RootVariableContract("name", "java.lang.String", true))))
                        .toList();
            }
        };
    }

    public static RenderContext context(String name) {
        return RenderContext.strict(Map.of("name", name));
    }

    public static void assertGreeting(String output) {
        if (!output.contains("Hello Harmonia")) {
            throw new AssertionError("Expected normalized Harmonia greeting but received: " + output);
        }
    }

    public record GreetingView(String name) {
    }
}
