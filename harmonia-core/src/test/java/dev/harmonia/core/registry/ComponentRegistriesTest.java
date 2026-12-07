package dev.harmonia.core.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.access.ModelAccessor;
import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class ComponentRegistriesTest {
    private static final RegistryVersion VERSION_1_0 = new RegistryVersion(1, 0);
    private static final ModelAccessorRegistry NO_ACCESSORS = modelType -> Optional.empty();

    @Test
    void composesRegistriesInStableModuleOrder() {
        ComponentRegistry beta = registry("example:beta", VERSION_1_0, "beta", "/beta.html");
        ComponentRegistry alpha = registry("example:alpha", VERSION_1_0, "alpha", "/alpha.html");

        ComponentRegistry composed =
                ComponentRegistries.compose("example:application", VERSION_1_0, List.of(beta, alpha));

        assertEquals(List.of("alpha", "beta"), composed.components().stream()
                .map(ComponentContract::name)
                .toList());
        assertEquals(List.of("/alpha.html", "/beta.html"), composed.templateResources());
    }

    @Test
    void rejectsDuplicateComponentNames() {
        ComponentRegistry first = registry("example:first", VERSION_1_0, "card", "/first.html");
        ComponentRegistry second = registry("example:second", VERSION_1_0, "card", "/second.html");

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> ComponentRegistries.compose(
                        "example:application", VERSION_1_0, List.of(first, second)));

        assertEquals("duplicate component name 'card' in example:first and example:second", failure.getMessage());
    }

    @Test
    void rejectsIncompatibleRegistryMajors() {
        ComponentRegistry incompatible =
                registry("example:future", new RegistryVersion(2, 0), "future", "/future.html");

        IllegalArgumentException failure = assertThrows(
                IllegalArgumentException.class,
                () -> ComponentRegistries.compose(
                        "example:application", VERSION_1_0, List.of(incompatible)));

        assertEquals(
                "registry example:future uses incompatible version 2.0; supported version is 1.0",
                failure.getMessage());
    }

    @Test
    void acceptsAdditiveMinorVersions() {
        ComponentRegistry newer =
                registry("example:newer", new RegistryVersion(1, 4), "newer", "/newer.html");

        ComponentRegistry composed =
                ComponentRegistries.compose("example:application", VERSION_1_0, List.of(newer));

        assertEquals(VERSION_1_0, composed.version());
    }

    @Test
    void retainsDirectAccessorReferences() {
        ModelAccessor accessor = new StubAccessor(String.class);
        ModelAccessorRegistry accessors =
                modelType -> modelType == String.class ? Optional.of(accessor) : Optional.empty();
        ComponentRegistry direct = registry(
                "example:direct", VERSION_1_0, "direct", "/direct.html", accessors);

        ComponentRegistry composed =
                ComponentRegistries.compose("example:application", VERSION_1_0, List.of(direct));

        assertSame(accessor, composed.accessors().find(String.class).orElseThrow());
    }

    private static ComponentRegistry registry(
            String moduleId,
            RegistryVersion version,
            String componentName,
            String templateResource) {
        return registry(moduleId, version, componentName, templateResource, NO_ACCESSORS);
    }

    private static ComponentRegistry registry(
            String moduleId,
            RegistryVersion version,
            String componentName,
            String templateResource,
            ModelAccessorRegistry accessors) {
        ComponentContract component = new ComponentContract(
                componentName,
                "example." + componentName,
                templateResource,
                "digest-" + componentName,
                List.of(),
                List.of(),
                List.of());
        return new TestRegistry(version, moduleId, List.of(component), accessors, List.of(templateResource));
    }

    private record TestRegistry(
            RegistryVersion version,
            String moduleId,
            List<ComponentContract> components,
            ModelAccessorRegistry accessors,
            List<String> templateResources)
            implements ComponentRegistry {
    }

    private record StubAccessor(Class<?> modelType) implements ModelAccessor {
        @Override
        public List<dev.harmonia.api.access.AccessMember> members() {
            return List.of();
        }

        @Override
        public dev.harmonia.api.access.AccessResult read(Object target, int memberId) {
            throw new UnsupportedOperationException();
        }

        @Override
        public dev.harmonia.api.access.AccessResult invoke(Object target, int memberId, Object[] arguments) {
            throw new UnsupportedOperationException();
        }

        @Override
        public dev.harmonia.api.access.AccessResult index(Object target, Object index) {
            throw new UnsupportedOperationException();
        }
    }
}
