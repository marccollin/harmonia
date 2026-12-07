package dev.harmonia.processor.model;

import java.util.List;

/** Associates a template path with its model type and declared root values. */
public record EntryPointDeclaration(
        String templatePath,
        String modelType,
        List<RootVariableDeclaration> roots) {
    /**
     * Copies the root declarations so the entry point remains stable after construction.
     *
     * @param templatePath template owned by this entry point
     * @param modelType fully qualified model type name
     * @param roots declared root values exposed by the model
     */
    public EntryPointDeclaration {
        roots = List.copyOf(roots);
    }
}
