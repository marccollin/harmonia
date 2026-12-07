package dev.harmonia.api.registry;

import java.util.HashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/** Associates a registered template with its model type and validated root variables. */
public record TemplateEntryPointContract(
        String templatePath,
        String modelType,
        List<RootVariableContract> roots) {
    public TemplateEntryPointContract {
        templatePath = requireText(templatePath, "templatePath");
        modelType = requireText(modelType, "modelType");
        roots = List.copyOf(roots);
        Set<String> names = new HashSet<>();
        for (RootVariableContract root : roots) {
            if (!names.add(root.name())) {
                throw new IllegalArgumentException("duplicate entry-point root: " + root.name());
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
}
