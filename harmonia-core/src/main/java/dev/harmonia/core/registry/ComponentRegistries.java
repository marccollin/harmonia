package dev.harmonia.core.registry;

import dev.harmonia.api.access.ModelAccessor;
import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.CompiledTemplate;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Combines generated component registries while checking module and contract consistency. */
public final class ComponentRegistries {
    private ComponentRegistries() {
    }

    public static ComponentRegistry compose(
            String applicationModuleId,
            RegistryVersion supportedVersion,
            Collection<? extends ComponentRegistry> registries) {
        requireText(applicationModuleId, "applicationModuleId");
        Objects.requireNonNull(supportedVersion, "supportedVersion");
        Objects.requireNonNull(registries, "registries");

        List<ComponentRegistry> orderedRegistries = registries.stream()
                .map(registry -> Objects.requireNonNull(registry, "registry"))
                .sorted(Comparator.comparing(ComponentRegistry::moduleId))
                .toList();
        validateRegistries(supportedVersion, orderedRegistries);

        List<ComponentContract> components = new ArrayList<>();
        Map<String, String> componentOwners = new HashMap<>();
        LinkedHashSet<String> resources = new LinkedHashSet<>();
        Map<String, StaticTypeContract> staticTypes = new java.util.TreeMap<>();
        Map<String, TemplateEntryPointContract> entryPoints = new java.util.TreeMap<>();
        List<CompiledTemplate> compiledTemplates = new ArrayList<>();
        for (ComponentRegistry registry : orderedRegistries) {
            compiledTemplates.addAll(registry.compiledTemplates());
            for (ComponentContract component : registry.components().stream()
                    .sorted(Comparator.comparing(ComponentContract::name))
                    .toList()) {
                String previousOwner = componentOwners.putIfAbsent(component.name(), registry.moduleId());
                if (previousOwner != null) {
                    throw new IllegalArgumentException("duplicate component name '" + component.name()
                            + "' in " + previousOwner + " and " + registry.moduleId());
                }
                components.add(component);
            }
            resources.addAll(registry.templateResources());
            for (StaticTypeContract type : registry.staticTypes().types()) {
                StaticTypeContract previous = staticTypes.putIfAbsent(type.typeSignature(), type);
                if (previous != null && !previous.equals(type)) {
                    throw new IllegalArgumentException(
                            "conflicting static type contract for " + type.typeSignature());
                }
            }
            for (TemplateEntryPointContract entryPoint : registry.templateEntryPoints()) {
                TemplateEntryPointContract previous =
                        entryPoints.putIfAbsent(entryPoint.templatePath(), entryPoint);
                if (previous != null) {
                    throw new IllegalArgumentException(
                            "duplicate template entry point for " + entryPoint.templatePath());
                }
            }
        }

        ModelAccessorRegistry accessors = new ComposedAccessorRegistry(orderedRegistries);
        return new ImmutableComponentRegistry(
                supportedVersion,
                applicationModuleId,
                components,
                accessors,
                resources.stream().sorted().toList(),
                StaticTypeRegistry.of(List.copyOf(staticTypes.values())),
                List.copyOf(entryPoints.values()),
                compiledTemplates);
    }

    private static void validateRegistries(
            RegistryVersion supportedVersion, List<ComponentRegistry> orderedRegistries) {
        String previousModuleId = null;
        for (ComponentRegistry registry : orderedRegistries) {
            String moduleId = requireText(registry.moduleId(), "registry.moduleId");
            Objects.requireNonNull(registry.version(), "registry.version");
            Objects.requireNonNull(registry.components(), "registry.components");
            Objects.requireNonNull(registry.accessors(), "registry.accessors");
            Objects.requireNonNull(registry.templateResources(), "registry.templateResources");
            Objects.requireNonNull(registry.staticTypes(), "registry.staticTypes");
            Objects.requireNonNull(registry.templateEntryPoints(), "registry.templateEntryPoints");
            if (moduleId.equals(previousModuleId)) {
                throw new IllegalArgumentException("duplicate registry module ID: " + moduleId);
            }
            previousModuleId = moduleId;
            if (!registry.version().isCompatibleWith(supportedVersion)) {
                throw new IllegalArgumentException("registry " + moduleId + " uses incompatible version "
                        + registry.version() + "; supported version is " + supportedVersion);
            }
        }
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    private record ImmutableComponentRegistry(
            RegistryVersion version,
            String moduleId,
            List<ComponentContract> components,
            ModelAccessorRegistry accessors,
            List<String> templateResources,
            StaticTypeRegistry staticTypes,
            List<TemplateEntryPointContract> templateEntryPoints,
            List<CompiledTemplate> compiledTemplates)
            implements ComponentRegistry {

        private ImmutableComponentRegistry {
            components = List.copyOf(components);
            templateResources = List.copyOf(templateResources);
            templateEntryPoints = List.copyOf(templateEntryPoints);
            compiledTemplates = List.copyOf(compiledTemplates);
        }
    }

    private static final class ComposedAccessorRegistry implements ModelAccessorRegistry {
        private final List<ComponentRegistry> registries;

        private ComposedAccessorRegistry(List<ComponentRegistry> registries) {
            this.registries = List.copyOf(registries);
        }

        @Override
        public Optional<ModelAccessor> find(Class<?> modelType) {
            Objects.requireNonNull(modelType, "modelType");
            for (ComponentRegistry registry : registries) {
                Optional<ModelAccessor> accessor = registry.accessors().find(modelType);
                if (accessor.isPresent()) {
                    return accessor;
                }
            }
            return Optional.empty();
        }
    }
}
