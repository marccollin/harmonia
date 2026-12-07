package dev.harmonia.api.registry;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Build-time contract for a component, its template, parameters, slots, and dependencies. */
public record ComponentContract(
        String name,
        String javaType,
        String templatePath,
        String templateDigest,
        List<ParameterContract> parameters,
        List<SlotContract> slots,
        List<String> dependencies) {

    public ComponentContract {
        name = requireText(name, "name");
        javaType = requireText(javaType, "javaType");
        templatePath = requireText(templatePath, "templatePath");
        templateDigest = requireText(templateDigest, "templateDigest");
        parameters = List.copyOf(parameters);
        slots = List.copyOf(slots);
        dependencies = List.copyOf(dependencies);
        requireUniqueNames(parameters.stream().map(ParameterContract::name).toList(), "parameter");
        requireUniqueNames(slots.stream().map(SlotContract::name).toList(), "slot");
    }

    private static String requireText(String value, String field) {
        Objects.requireNonNull(value, field);
        if (value.isBlank()) {
            throw new IllegalArgumentException(field + " must not be blank");
        }
        return value;
    }

    private static void requireUniqueNames(List<String> names, String kind) {
        Set<String> unique = new HashSet<>();
        for (String name : names) {
            if (!unique.add(name)) {
                throw new IllegalArgumentException("duplicate " + kind + " name: " + name);
            }
        }
    }
}
