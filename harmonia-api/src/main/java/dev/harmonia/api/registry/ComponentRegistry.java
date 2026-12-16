package dev.harmonia.api.registry;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.access.StaticTypeRegistry;
import java.util.List;

/** Build-time description of the components, templates, and model accessors in an application. */
public interface ComponentRegistry {
    /** Version of the registry contract understood by this runtime. */
    RegistryVersion version();

    /** Stable identifier for the module that produced this registry. */
    String moduleId();

    /** Components available to template rendering. */
    List<ComponentContract> components();

    /** Generated accessors for model types referenced by the templates. */
    ModelAccessorRegistry accessors();

    /** Template resource paths included in this registry. */
    List<String> templateResources();

    /** Static type descriptions used by build-time validation. */
    default StaticTypeRegistry staticTypes() {
        return StaticTypeRegistry.empty();
    }

    /** Declared template/model pairs that receive entry-point validation. */
    default List<TemplateEntryPointContract> templateEntryPoints() {
        return List.of();
    }

    /** Build-time generated renderers; templates without one are interpreted. */
    default List<CompiledTemplate> compiledTemplates() {
        return List.of();
    }
}
