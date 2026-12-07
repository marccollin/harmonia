package dev.harmonia.core.validation;

import dev.harmonia.core.type.TypeRef;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/** Nested variable bindings and their types used during expression validation. */
public final class TypeScope {
    private final TypeScope parent;
    private final Map<String, TypeRef> bindings;
    private final boolean complete;

    private TypeScope(TypeScope parent, Map<String, TypeRef> bindings, boolean complete) {
        this.parent = parent;
        this.bindings = Map.copyOf(new LinkedHashMap<>(bindings));
        this.complete = complete;
    }

    /** Creates a scope where absent names are known to be invalid. */
    public static TypeScope complete(Map<String, TypeRef> bindings) {
        return new TypeScope(null, bindings, true);
    }

    /** Creates a scope where absent names may be supplied dynamically. */
    public static TypeScope incomplete(Map<String, TypeRef> bindings) {
        return new TypeScope(null, bindings, false);
    }

    /** Adds a nested scope whose bindings take precedence over this scope. */
    public TypeScope child(Map<String, TypeRef> localBindings) {
        return new TypeScope(this, localBindings, complete);
    }

    public Optional<TypeRef> find(String name) {
        Objects.requireNonNull(name, "name");
        TypeRef value = bindings.get(name);
        if (value != null) {
            return Optional.of(value);
        }
        return parent == null ? Optional.empty() : parent.find(name);
    }

    public boolean complete() {
        return complete;
    }
}
