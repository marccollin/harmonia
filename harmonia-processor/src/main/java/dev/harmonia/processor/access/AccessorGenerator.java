package dev.harmonia.processor.access;

import java.io.IOException;
import java.io.Writer;
import javax.annotation.processing.Filer;
import javax.lang.model.element.ElementKind;
import javax.tools.JavaFileObject;

/** Generates a model accessor that reads the eligible members of one Java type. */
public final class AccessorGenerator {
    /** Package used for generated accessors and registries. */
    public static final String PACKAGE = "dev.harmonia.generated";
    private final Filer filer;

    /**
     * Creates a generator that writes sources through the processing environment's filer.
     *
     * @param filer annotation-processing filer used to create source files
     */
    public AccessorGenerator(Filer filer) {
        this.filer = filer;
    }

    /**
     * Writes an accessor for the supplied model and returns its fully qualified class name.
     *
     * @param model inspected model type and its eligible members
     * @return the generated accessor's fully qualified name
     * @throws IOException if the filer cannot create or write the source file
     */
    public String generate(AccessorModelBuilder.AccessorModel model) throws IOException {
        String className = className(model.type().getQualifiedName().toString());
        JavaFileObject file = filer.createSourceFile(PACKAGE + "." + className, model.type());
        try (Writer writer = file.openWriter()) {
            writer.append("package ").append(PACKAGE).append(";\n")
                    .append("public final class ").append(className)
                    .append(" implements dev.harmonia.api.access.ModelAccessor {\n")
                    .append("public Class<?> modelType(){return ").append(model.type().getQualifiedName()).append(".class;}\n")
                    .append("public java.util.List<dev.harmonia.api.access.AccessMember> members(){return java.util.List.of(");
            for (int i = 0; i < model.members().size(); i++) {
                AccessorModelBuilder.AccessorMember member = model.members().get(i);
                if (i != 0) writer.append(",");
                writer.append("new dev.harmonia.api.access.AccessMember(").append(String.valueOf(member.id())).append(",\"")
                        .append(escape(member.name())).append("\",dev.harmonia.api.access.AccessMember.Kind.")
                        .append(member.kind().name()).append(",java.util.List.of(");
                for (int p = 0; p < member.arguments().size(); p++) {
                    if (p != 0) writer.append(",");
                    writer.append("\"").append(escape(member.arguments().get(p).toString())).append("\"");
                }
                writer.append("),\"").append(escape(member.returnType().toString())).append("\")");
            }
            writer.append(");}\n")
                    .append("public dev.harmonia.api.access.AccessResult read(Object target,int id){")
                    .append(model.type().getQualifiedName()).append(" value=(").append(model.type().getQualifiedName()).append(")target;switch(id){");
            for (AccessorModelBuilder.AccessorMember member : model.members()) {
                if (member.kind() == AccessorModelBuilder.Kind.PROPERTY) {
                    writer.append("case ").append(String.valueOf(member.id())).append(":return dev.harmonia.api.access.AccessResult.resolved(value.")
                            .append(member.element().getSimpleName());
                    if (member.element().getKind() == ElementKind.METHOD || member.element().getKind() == ElementKind.RECORD_COMPONENT) writer.append("()");
                    writer.append(");");
                }
            }
            writer.append("default:return dev.harmonia.api.access.AccessResult.unresolved();}}\n")
                    .append("public dev.harmonia.api.access.AccessResult invoke(Object target,int id,Object[] arguments){")
                    .append(model.type().getQualifiedName()).append(" value=(").append(model.type().getQualifiedName()).append(")target;switch(id){");
            for (AccessorModelBuilder.AccessorMember member : model.members()) {
                if (member.kind() == AccessorModelBuilder.Kind.METHOD) {
                    writer.append("case ").append(String.valueOf(member.id())).append(":return dev.harmonia.api.access.AccessResult.resolved(value.")
                            .append(member.element().getSimpleName()).append("(");
                    for (int p = 0; p < member.arguments().size(); p++) {
                        if (p != 0) writer.append(",");
                        writer.append("(").append(member.arguments().get(p).toString()).append(")arguments[").append(String.valueOf(p)).append("]");
                    }
                    writer.append("));");
                }
            }
            writer.append("default:return dev.harmonia.api.access.AccessResult.unresolved();}}\n")
                    .append("public dev.harmonia.api.access.AccessResult index(Object target,Object index){")
                    .append(model.type().getQualifiedName()).append(" value=(").append(model.type().getQualifiedName()).append(")target;");
            AccessorModelBuilder.AccessorMember index = model.members().stream()
                    .filter(member -> member.kind() == AccessorModelBuilder.Kind.INDEX).findFirst().orElse(null);
            if (index == null) writer.append("return dev.harmonia.api.access.AccessResult.unresolved();");
            else writer.append("return dev.harmonia.api.access.AccessResult.resolved(value.").append(index.element().getSimpleName())
                    .append("((").append(index.arguments().get(0).toString()).append(")index));");
            writer.append("}}\n");
        }
        return PACKAGE + "." + className;
    }

    /**
     * Creates a stable, legal generated class name for a qualified model type.
     *
     * @param type qualified Java type name
     * @return generated class name
     */
    public static String className(String type) {
        return "HarmoniaAccessor_" + type.replaceAll("[^A-Za-z0-9]", "_") + "_" + Integer.toUnsignedString(type.hashCode(), 36);
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
