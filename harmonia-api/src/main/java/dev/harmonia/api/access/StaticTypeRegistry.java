package dev.harmonia.api.access;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/** Supplies the static type contracts used when validating template expressions. */
public interface StaticTypeRegistry {
    /** All type contracts in this registry. */
    List<StaticTypeContract> types();

    /** Finds a type by its canonical type signature. */
    default Optional<StaticTypeContract> find(String typeSignature) {
        return types().stream().filter(type -> type.typeSignature().equals(typeSignature)).findFirst();
    }

    /** Returns a registry with no known types. */
    static StaticTypeRegistry empty() {
        return ImmutableStaticTypeRegistry.EMPTY;
    }

    /** Creates an immutable registry and rejects duplicate type signatures. */
    static StaticTypeRegistry of(List<StaticTypeContract> types) {
        return new ImmutableStaticTypeRegistry(types);
    }

    final class ImmutableStaticTypeRegistry implements StaticTypeRegistry {
        private static final ImmutableStaticTypeRegistry EMPTY = new ImmutableStaticTypeRegistry(List.of());
        private final List<StaticTypeContract> types;
        private final Map<String, StaticTypeContract> bySignature;

        private ImmutableStaticTypeRegistry(List<StaticTypeContract> source) {
            List<StaticTypeContract> copy = List.copyOf(source);
            Map<String, StaticTypeContract> indexed = new LinkedHashMap<>();
            for (StaticTypeContract type : copy) {
                StaticTypeContract previous = indexed.putIfAbsent(type.typeSignature(), type);
                if (previous != null) {
                    throw new IllegalArgumentException("duplicate static type: " + type.typeSignature());
                }
            }
            types = copy;
            bySignature = Map.copyOf(indexed);
        }

        @Override
        public List<StaticTypeContract> types() {
            return types;
        }

        @Override
        public Optional<StaticTypeContract> find(String typeSignature) {
            return Optional.ofNullable(bySignature.get(typeSignature));
        }

        @Override
        public boolean equals(Object other) {
            return other instanceof StaticTypeRegistry registry && types.equals(registry.types());
        }

        @Override
        public int hashCode() {
            return types.hashCode();
        }

        @Override
        public String toString() {
            return types.toString();
        }
    }
}
