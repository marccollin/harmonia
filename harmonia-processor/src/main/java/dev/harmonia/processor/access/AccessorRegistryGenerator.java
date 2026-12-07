package dev.harmonia.processor.access;

import java.io.IOException;
import java.io.Writer;
import java.util.List;
import javax.annotation.processing.Filer;
import javax.tools.JavaFileObject;

/** Generates the registry that resolves model classes to their generated accessors. */
public final class AccessorRegistryGenerator {
    private final Filer filer;

    /**
     * Creates a registry generator backed by the annotation-processing filer.
     *
     * @param filer annotation-processing filer used to create source files
     */
    public AccessorRegistryGenerator(Filer filer) {
        this.filer = filer;
    }

    /**
     * Generates the default model-accessor registry.
     *
     * @param accessorClasses fully qualified generated accessor class names
     * @return the registry's fully qualified class name
     * @throws IOException if the filer cannot create or write the source file
     */
    public String generate(List<String> accessorClasses) throws IOException {
        return generate(accessorClasses, "HarmoniaModelAccessors");
    }

    /**
     * Generates a model-accessor registry with the requested simple class name.
     *
     * @param accessorClasses fully qualified generated accessor class names
     * @param simpleName registry class name, without a package
     * @return the registry's fully qualified class name
     * @throws IOException if the filer cannot create or write the source file
     */
    public String generate(List<String> accessorClasses, String simpleName) throws IOException {
        String type = AccessorGenerator.PACKAGE + "." + simpleName;
        JavaFileObject file = filer.createSourceFile(type);
        try (Writer writer = file.openWriter()) {
            writer.append("package ").append(AccessorGenerator.PACKAGE).append(";\n")
                    .append("public final class ").append(simpleName)
                    .append(" implements dev.harmonia.api.access.ModelAccessorRegistry {\n")
                    .append("private static final java.util.Map<Class<?>,dev.harmonia.api.access.ModelAccessor> ACCESSORS;\nstatic{")
                    .append("java.util.Map<Class<?>,dev.harmonia.api.access.ModelAccessor> values=new java.util.LinkedHashMap<>();");
            for (String accessor : accessorClasses.stream().sorted().toList()) {
                writer.append("{dev.harmonia.api.access.ModelAccessor accessor=new ").append(accessor)
                        .append("(); values.put(accessor.modelType(),accessor);}");
            }
            writer.append("ACCESSORS=java.util.Map.copyOf(values);}\n")
                    .append("public java.util.Optional<dev.harmonia.api.access.ModelAccessor> find(Class<?> type){")
                    .append("return java.util.Optional.ofNullable(ACCESSORS.get(type));}}\n");
        }
        return type;
    }
}
