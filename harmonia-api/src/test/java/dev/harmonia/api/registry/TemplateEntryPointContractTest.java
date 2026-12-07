package dev.harmonia.api.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.TemplateEntryPoint;
import dev.harmonia.api.access.StaticTypeRegistry;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.Test;

final class TemplateEntryPointContractTest {
    @Test
    void annotation_is_source_retained_and_contracts_are_immutable() {
        assertEquals(
                RetentionPolicy.SOURCE,
                TemplateEntryPoint.class.getAnnotation(Retention.class).value());
        List<RootVariableContract> roots =
                new ArrayList<>(List.of(new RootVariableContract("product", "example.Product", true)));
        TemplateEntryPointContract entryPoint =
                new TemplateEntryPointContract("views/store.html", "example.StoreView", roots);
        roots.clear();

        assertEquals("product", entryPoint.roots().get(0).name());
        assertThrows(UnsupportedOperationException.class, () -> entryPoint.roots().clear());
    }

    @Test
    void component_registry_defaults_preserve_legacy_metadata() {
        ComponentRegistry registry = new ComponentRegistry() {
            @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
            @Override public String moduleId() { return "legacy"; }
            @Override public List<ComponentContract> components() { return List.of(); }
            @Override public dev.harmonia.api.access.ModelAccessorRegistry accessors() {
                return type -> java.util.Optional.empty();
            }
            @Override public List<String> templateResources() { return List.of(); }
        };

        assertEquals(StaticTypeRegistry.empty(), registry.staticTypes());
        assertEquals(List.of(), registry.templateEntryPoints());
    }
}
