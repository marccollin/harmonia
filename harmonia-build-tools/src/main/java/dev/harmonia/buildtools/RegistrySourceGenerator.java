package dev.harmonia.buildtools;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import java.util.Comparator;
import java.util.List;

/** Writes inspectable, deterministic Java registries containing only direct references. */
public final class RegistrySourceGenerator {
    public String moduleSource(
            String moduleId, String className, List<ComponentContract> components, List<String> resources) {
        return moduleSource(moduleId, className, components, resources, "type -> java.util.Optional.empty()", 1, 0);
    }

    public String moduleSource(
            String moduleId,
            String className,
            List<ComponentContract> components,
            List<String> resources,
            String accessorsExpression) {
        return moduleSource(moduleId, className, components, resources, accessorsExpression, 1, 0);
    }

    public String moduleSource(
            String moduleId,
            String className,
            List<ComponentContract> components,
            List<String> resources,
            String accessorsExpression,
            int major,
            int minor) {
        return moduleSource(
                moduleId,
                className,
                components,
                resources,
                accessorsExpression,
                List.of(),
                List.of(),
                major,
                minor);
    }

    public String moduleSource(
            String moduleId,
            String className,
            List<ComponentContract> components,
            List<String> resources,
            String accessorsExpression,
            List<StaticTypeContract> staticTypes,
            List<TemplateEntryPointContract> entryPoints,
            int major,
            int minor) {
        return moduleSource(
                moduleId, className, components, resources, accessorsExpression, staticTypes, entryPoints,
                List.of(), major, minor);
    }

    public String moduleSource(
            String moduleId,
            String className,
            List<ComponentContract> components,
            List<String> resources,
            String accessorsExpression,
            List<StaticTypeContract> staticTypes,
            List<TemplateEntryPointContract> entryPoints,
            List<String> compiledClasses,
            int major,
            int minor) {
        int separator = className.lastIndexOf('.');
        String packageName = separator < 0 ? "" : className.substring(0, separator);
        String simpleName = separator < 0 ? className : className.substring(separator + 1);
        StringBuilder source = new StringBuilder();
        if (!packageName.isEmpty()) source.append("package ").append(packageName).append(";\n\n");
        source.append("public final class ").append(simpleName)
                .append(" implements dev.harmonia.api.registry.ComponentRegistry {\n")
                .append("  public dev.harmonia.api.registry.RegistryVersion version() { return new dev.harmonia.api.registry.RegistryVersion(")
                .append(major).append(", ").append(minor).append("); }\n")
                .append("  public String moduleId() { return \"").append(escape(moduleId)).append("\"; }\n")
                .append("  public java.util.List<dev.harmonia.api.registry.ComponentContract> components() { return java.util.List.of(");
        List<ComponentContract> orderedComponents = components.stream().sorted(Comparator.comparing(ComponentContract::name)).toList();
        for (int index = 0; index < orderedComponents.size(); index++) {
            if (index > 0) source.append(',');
            component(source, orderedComponents.get(index));
        }
        source.append("); }\n")
                .append("  public dev.harmonia.api.access.ModelAccessorRegistry accessors() { return ")
                .append(accessorsExpression).append("; }\n")
                .append("  public dev.harmonia.api.access.StaticTypeRegistry staticTypes() { return ")
                .append("dev.harmonia.api.access.StaticTypeRegistry.of(java.util.List.of(");
        List<StaticTypeContract> orderedTypes = staticTypes.stream()
                .sorted(Comparator.comparing(StaticTypeContract::typeSignature))
                .toList();
        for (int index = 0; index < orderedTypes.size(); index++) {
            if (index > 0) source.append(',');
            staticType(source, orderedTypes.get(index));
        }
        source.append(")); }\n")
                .append("  public java.util.List<dev.harmonia.api.registry.TemplateEntryPointContract> templateEntryPoints() { ")
                .append("return java.util.List.of(");
        List<TemplateEntryPointContract> orderedEntryPoints = entryPoints.stream()
                .sorted(Comparator.comparing(TemplateEntryPointContract::templatePath))
                .toList();
        for (int index = 0; index < orderedEntryPoints.size(); index++) {
            if (index > 0) source.append(',');
            entryPoint(source, orderedEntryPoints.get(index));
        }
        source.append("); }\n")
                .append("  public java.util.List<dev.harmonia.api.registry.CompiledTemplate> compiledTemplates() { ")
                .append("return java.util.List.of(");
        for (int index = 0; index < compiledClasses.size(); index++) {
            if (index > 0) source.append(',');
            source.append("new ").append(compiledClasses.get(index)).append("()");
        }
        source.append("); }\n")
                .append("  public java.util.List<String> templateResources() { return java.util.List.of(");
        appendStrings(source, resources.stream().sorted().toList());
        source.append("); }\n")
                .append("}\n");
        return source.toString();
    }

    public String applicationSource(String moduleId, String className, List<String> registryClasses) {
        return applicationSource(moduleId, className, registryClasses, 1, 0);
    }

    public String applicationSource(String moduleId, String className, List<String> registryClasses, int major, int minor) {
        int separator = className.lastIndexOf('.');
        String packageName = separator < 0 ? "" : className.substring(0, separator);
        String simpleName = separator < 0 ? className : className.substring(separator + 1);
        StringBuilder source = new StringBuilder();
        if (!packageName.isEmpty()) source.append("package ").append(packageName).append(";\n\n");
        source.append("public final class ").append(simpleName)
                .append(" implements dev.harmonia.api.registry.ComponentRegistry {\n")
                .append("  private static final dev.harmonia.api.registry.ComponentRegistry REGISTRY = ")
                .append("dev.harmonia.core.registry.ComponentRegistries.compose(\"").append(escape(moduleId)).append("\", ")
                .append("new dev.harmonia.api.registry.RegistryVersion(").append(major).append(", ").append(minor)
                .append("), java.util.List.of(");
        List<String> ordered = registryClasses.stream().sorted().toList();
        for (int index = 0; index < ordered.size(); index++) {
            if (index > 0) source.append(',');
            source.append("new ").append(ordered.get(index)).append("()");
        }
        source.append("));\n")
                .append("  public dev.harmonia.api.registry.RegistryVersion version() { return REGISTRY.version(); }\n")
                .append("  public String moduleId() { return REGISTRY.moduleId(); }\n")
                .append("  public java.util.List<dev.harmonia.api.registry.ComponentContract> components() { return REGISTRY.components(); }\n")
                .append("  public dev.harmonia.api.access.ModelAccessorRegistry accessors() { return REGISTRY.accessors(); }\n")
                .append("  public dev.harmonia.api.access.StaticTypeRegistry staticTypes() { return REGISTRY.staticTypes(); }\n")
                .append("  public java.util.List<dev.harmonia.api.registry.TemplateEntryPointContract> templateEntryPoints() { ")
                .append("return REGISTRY.templateEntryPoints(); }\n")
                .append("  public java.util.List<dev.harmonia.api.registry.CompiledTemplate> compiledTemplates() { ")
                .append("return REGISTRY.compiledTemplates(); }\n")
                .append("  public java.util.List<String> templateResources() { return REGISTRY.templateResources(); }\n")
                .append("}\n");
        return source.toString();
    }

    private static void staticType(StringBuilder source, StaticTypeContract type) {
        source.append("new dev.harmonia.api.access.StaticTypeContract(\"")
                .append(escape(type.typeSignature())).append("\",java.util.List.of(");
        for (int index = 0; index < type.members().size(); index++) {
            if (index > 0) source.append(',');
            StaticMemberContract member = type.members().get(index);
            source.append("new dev.harmonia.api.access.StaticMemberContract(\"")
                    .append(escape(member.name())).append("\",dev.harmonia.api.access.StaticMemberContract.Kind.")
                    .append(member.kind()).append(",java.util.List.of(");
            appendStrings(source, member.argumentTypes());
            source.append("),\"").append(escape(member.returnType())).append("\")");
        }
        source.append("))");
    }

    private static void entryPoint(StringBuilder source, TemplateEntryPointContract entryPoint) {
        source.append("new dev.harmonia.api.registry.TemplateEntryPointContract(\"")
                .append(escape(entryPoint.templatePath())).append("\",\"")
                .append(escape(entryPoint.modelType())).append("\",java.util.List.of(");
        for (int index = 0; index < entryPoint.roots().size(); index++) {
            if (index > 0) source.append(',');
            RootVariableContract root = entryPoint.roots().get(index);
            source.append("new dev.harmonia.api.registry.RootVariableContract(\"")
                    .append(escape(root.name())).append("\",\"")
                    .append(escape(root.typeSignature())).append("\",")
                    .append(root.required()).append(')');
        }
        source.append("))");
    }

    public String providerSource(String className, String registryClass) {
        int separator = className.lastIndexOf('.');
        String packageName = separator < 0 ? "" : className.substring(0, separator);
        String simpleName = separator < 0 ? className : className.substring(separator + 1);
        return (packageName.isEmpty() ? "" : "package " + packageName + ";\n\n")
                + "public final class " + simpleName + " implements dev.harmonia.api.registry.ComponentRegistryProvider {\n"
                + "  public dev.harmonia.api.registry.ComponentRegistry registry() { return new " + registryClass + "(); }\n"
                + "}\n";
    }

    private static void component(StringBuilder source, ComponentContract component) {
        source.append("new dev.harmonia.api.registry.ComponentContract(\"").append(escape(component.name()))
                .append("\",\"").append(escape(component.javaType())).append("\",\"")
                .append(escape(component.templatePath())).append("\",\"").append(escape(component.templateDigest()))
                .append("\",java.util.List.of(");
        List<ParameterContract> parameters = component.parameters().stream()
                .sorted(Comparator.comparing(ParameterContract::name)).toList();
        for (int index = 0; index < parameters.size(); index++) {
            if (index > 0) source.append(',');
            ParameterContract parameter = parameters.get(index);
            source.append("new dev.harmonia.api.registry.ParameterContract(\"").append(escape(parameter.name()))
                    .append("\",\"").append(escape(parameter.typeSignature())).append("\",")
                    .append(parameter.required()).append(",dev.harmonia.api.registry.ParameterContract.DefaultKind.")
                    .append(parameter.defaultKind()).append(',');
            parameter.defaultValue().ifPresentOrElse(
                    value -> source.append("java.util.Optional.of(\"").append(escape(value)).append("\")"),
                    () -> source.append("java.util.Optional.empty()"));
            source.append(',');
            parameter.accessorType().ifPresentOrElse(
                    value -> source.append("java.util.Optional.of(\"").append(escape(value)).append("\")"),
                    () -> source.append("java.util.Optional.empty()"));
            source.append(')');
        }
        source.append("),java.util.List.of(");
        List<SlotContract> slots = component.slots().stream().sorted(Comparator.comparing(SlotContract::name)).toList();
        for (int index = 0; index < slots.size(); index++) {
            if (index > 0) source.append(',');
            SlotContract slot = slots.get(index);
            source.append("new dev.harmonia.api.registry.SlotContract(\"").append(escape(slot.name())).append("\",")
                    .append(slot.required()).append(',').append(slot.hasFallback()).append(')');
        }
        source.append("),java.util.List.of(");
        appendStrings(source, component.dependencies().stream().sorted().toList());
        source.append("))");
    }

    private static void appendStrings(StringBuilder source, List<String> values) {
        for (int index = 0; index < values.size(); index++) {
            if (index > 0) source.append(',');
            source.append('"').append(escape(values.get(index))).append('"');
        }
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"").replace("\n", "\\n").replace("\r", "\\r");
    }
}
