package dev.harmonia.processor.model;

import java.util.List;

/** Captures the template binding and parameter declarations for an annotated component. */
public record ComponentDeclaration(String name, String javaType, String template, List<ParameterDeclaration> parameters) {
    /**
     * Copies the parameter list so the declaration cannot be changed after construction.
     *
     * @param name component name used in templates
     * @param javaType fully qualified Java type name
     * @param template template path associated with the component
     * @param parameters declared component parameters
     */
    public ComponentDeclaration {
        parameters = List.copyOf(parameters);
    }
}
