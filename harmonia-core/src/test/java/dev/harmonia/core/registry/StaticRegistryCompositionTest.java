package dev.harmonia.core.registry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import java.util.List;
import org.junit.jupiter.api.Test;

final class StaticRegistryCompositionTest {
    private static final RegistryVersion VERSION = new RegistryVersion(1, 1);

    @Test
    void deduplicates_identical_types_and_accepts_empty_legacy_metadata() {
        StaticTypeContract product = product("java.lang.String");
        ComponentRegistry composed = ComponentRegistries.compose(
                "application",
                VERSION,
                List.of(registry("a", StaticTypeRegistry.of(List.of(product)), List.of()),
                        registry("b", StaticTypeRegistry.of(List.of(product)), List.of()),
                        registry("legacy", StaticTypeRegistry.empty(), List.of())));

        assertEquals(List.of(product), composed.staticTypes().types());
    }

    @Test
    void rejects_conflicting_types_and_entry_point_owners() {
        assertThrows(
                IllegalArgumentException.class,
                () -> ComponentRegistries.compose(
                        "application",
                        VERSION,
                        List.of(
                                registry("a", StaticTypeRegistry.of(List.of(product("java.lang.String"))), List.of()),
                                registry("b", StaticTypeRegistry.of(List.of(product("int"))), List.of()))));
        TemplateEntryPointContract view = new TemplateEntryPointContract(
                "views/store.html",
                "example.StoreView",
                List.of(new RootVariableContract("product", "example.Product", true)));
        assertThrows(
                IllegalArgumentException.class,
                () -> ComponentRegistries.compose(
                        "application",
                        VERSION,
                        List.of(
                                registry("a", StaticTypeRegistry.empty(), List.of(view)),
                                registry("b", StaticTypeRegistry.empty(), List.of(view)))));
    }

    private static StaticTypeContract product(String returnType) {
        return new StaticTypeContract(
                "example.Product",
                List.of(new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), returnType)));
    }

    private static ComponentRegistry registry(
            String moduleId, StaticTypeRegistry types, List<TemplateEntryPointContract> entries) {
        return new ComponentRegistry() {
            @Override public RegistryVersion version() { return VERSION; }
            @Override public String moduleId() { return moduleId; }
            @Override public List<ComponentContract> components() { return List.of(); }
            @Override public dev.harmonia.api.access.ModelAccessorRegistry accessors() {
                return type -> java.util.Optional.empty();
            }
            @Override public List<String> templateResources() { return List.of(); }
            @Override public StaticTypeRegistry staticTypes() { return types; }
            @Override public List<TemplateEntryPointContract> templateEntryPoints() { return entries; }
        };
    }
}
