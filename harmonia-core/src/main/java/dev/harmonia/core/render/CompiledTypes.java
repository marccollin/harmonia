package dev.harmonia.core.render;

import dev.harmonia.core.type.TypeRef;
import dev.harmonia.core.type.TypeSystem;
import dev.harmonia.api.access.StaticTypeRegistry;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Static type information that lets {@link CompiledProgramGenerator} read model properties with direct Java
 * calls instead of generated accessors.
 *
 * <p>{@code roots} are the declared types of the template's root variables (from its component parameters or
 * its {@code @TemplateEntryPoint}). {@code javaAccess} maps a model type's canonical name to, for each of its
 * properties, the Java member that reads it: {@code "name()"} for a record component or method, or
 * {@code "name"} for a public field. Only types listed there are read directly; types are never trusted at
 * runtime: every direct read is guarded by an exact-class check and falls back to the accessor path.
 */
public record CompiledTypes(TypeSystem types, Map<String, TypeRef> roots, Map<String, Map<String, String>> javaAccess) {
    private static final CompiledTypes NONE =
            new CompiledTypes(new TypeSystem(StaticTypeRegistry.empty()), Map.of(), Map.of());

    public CompiledTypes {
        Objects.requireNonNull(types, "types");
        roots = Map.copyOf(roots);
        javaAccess = Map.copyOf(javaAccess);
    }

    /** No type information: every property read goes through the generated accessors. */
    public static CompiledTypes none() {
        return NONE;
    }

    /** The Java member reading {@code property} on the exact class {@code typeName}, if it may be called directly. */
    Optional<String> access(String typeName, String property) {
        Map<String, String> members = javaAccess.get(typeName);
        return members == null ? Optional.empty() : Optional.ofNullable(members.get(property));
    }
}
