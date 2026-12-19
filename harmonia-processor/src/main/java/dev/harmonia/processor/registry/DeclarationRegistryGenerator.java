package dev.harmonia.processor.registry;

import dev.harmonia.processor.access.AccessorGenerator;
import dev.harmonia.processor.access.AccessorModelBuilder;
import dev.harmonia.processor.model.ComponentDeclaration;
import dev.harmonia.processor.model.EntryPointDeclaration;
import dev.harmonia.processor.model.ParameterDeclaration;
import dev.harmonia.processor.model.RootVariableDeclaration;
import java.io.IOException;
import java.io.Writer;
import java.util.Comparator;
import java.util.List;
import javax.annotation.processing.Filer;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.TypeParameterElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;
import javax.lang.model.util.Types;
import javax.tools.JavaFileObject;

/** Emits build-only Java declarations; final component registries are generated after template validation. */
public final class DeclarationRegistryGenerator {
    private final Filer filer;
    private final Elements elements;
    private final Types types;

    /**
     * Creates a generator that writes registry sources through the annotation-processing filer.
     *
     * @param filer annotation-processing filer used to create source files
     * @param elements element utilities of the current compilation
     * @param types type utilities of the current compilation
     */
    public DeclarationRegistryGenerator(Filer filer, Elements elements, Types types) {
        this.filer = filer;
        this.elements = elements;
        this.types = types;
    }

    /**
     * Writes the module's component, static-type, and entry-point declarations.
     *
     * @param moduleId identifier associated with the generated declarations
     * @param declarations discovered component declarations
     * @param staticModels model types and members available for static validation
     * @param entryPoints template entry-point models
     * @param accessorRegistry fully qualified generated accessor-registry name
     * @param className generated declaration-registry simple name
     * @throws IOException if the filer cannot create or write the source file
     */
    public void generate(
            String moduleId,
            List<ComponentDeclaration> declarations,
            List<AccessorModelBuilder.AccessorModel> staticModels,
            List<EntryPointDeclaration> entryPoints,
            String accessorRegistry,
            String className) throws IOException {
        JavaFileObject file = filer.createSourceFile(AccessorGenerator.PACKAGE + "." + className);
        try (Writer writer = file.openWriter()) {
            writer.append("package ").append(AccessorGenerator.PACKAGE).append(";\n")
                    .append("public final class ").append(className).append(" {\n")
                    .append("public static final String MODULE_ID=\"").append(escape(moduleId)).append("\";\n")
                    .append("public static final String ACCESSORS=\"").append(escape(accessorRegistry)).append("\";\n")
                    .append("public static java.util.List<Declaration> declarations(){return java.util.List.of(");
            List<ComponentDeclaration> ordered = declarations.stream().sorted(Comparator.comparing(ComponentDeclaration::name)).toList();
            for (int i = 0; i < ordered.size(); i++) {
                if (i != 0) writer.append(",");
                ComponentDeclaration declaration = ordered.get(i);
                writer.append("new Declaration(\"").append(escape(declaration.name())).append("\",\"")
                        .append(escape(declaration.javaType())).append("\",\"").append(escape(declaration.template())).append("\",java.util.List.of(");
                for (int p = 0; p < declaration.parameters().size(); p++) {
                    if (p != 0) writer.append(",");
                    ParameterDeclaration parameter = declaration.parameters().get(p);
                    writer.append("new Parameter(\"").append(escape(parameter.name())).append("\",\"").append(escape(parameter.type()))
                            .append("\",").append(Boolean.toString(parameter.required())).append(",").append(Boolean.toString(parameter.hasDefault()))
                            .append(",\"").append(escape(parameter.defaultValue())).append("\")");
                }
                writer.append("))");
            }
            writer.append(");}\n")
                    .append("public static java.util.List<StaticType> staticTypes(){return java.util.List.of(");
            List<AccessorModelBuilder.AccessorModel> orderedModels = staticModels.stream()
                    .sorted(Comparator.comparing(model -> model.type().getQualifiedName().toString()))
                    .toList();
            for (int i = 0; i < orderedModels.size(); i++) {
                if (i != 0) writer.append(",");
                AccessorModelBuilder.AccessorModel model = orderedModels.get(i);
                writer.append("new StaticType(\"")
                        .append(escape(typeSignature(model.type())))
                        .append("\",java.util.List.of(");
                for (int memberIndex = 0; memberIndex < model.members().size(); memberIndex++) {
                    if (memberIndex != 0) writer.append(",");
                    AccessorModelBuilder.AccessorMember member = model.members().get(memberIndex);
                    writer.append("new StaticMember(\"").append(escape(member.name())).append("\",\"")
                            .append(member.kind().name()).append("\",java.util.List.of(");
                    for (int argument = 0; argument < member.arguments().size(); argument++) {
                        if (argument != 0) writer.append(",");
                        writer.append("\"").append(escape(member.arguments().get(argument).toString())).append("\"");
                    }
                    writer.append("),\"").append(escape(member.returnType().toString())).append("\",\"")
                            .append(escape(javaAccess(model, member))).append("\")");
                }
                writer.append("))");
            }
            writer.append(");}\n")
                    .append("public static java.util.List<EntryPoint> entryPoints(){return java.util.List.of(");
            List<EntryPointDeclaration> orderedEntryPoints = entryPoints.stream()
                    .sorted(Comparator.comparing(EntryPointDeclaration::templatePath))
                    .toList();
            for (int i = 0; i < orderedEntryPoints.size(); i++) {
                if (i != 0) writer.append(",");
                EntryPointDeclaration entryPoint = orderedEntryPoints.get(i);
                writer.append("new EntryPoint(\"").append(escape(entryPoint.templatePath())).append("\",\"")
                        .append(escape(entryPoint.modelType())).append("\",java.util.List.of(");
                for (int root = 0; root < entryPoint.roots().size(); root++) {
                    if (root != 0) writer.append(",");
                    RootVariableDeclaration variable = entryPoint.roots().get(root);
                    writer.append("new Root(\"").append(escape(variable.name())).append("\",\"")
                            .append(escape(variable.type())).append("\",")
                            .append(Boolean.toString(variable.required())).append(")");
                }
                writer.append("))");
            }
            writer.append(");}\n")
                    .append("public record Declaration(String name,String javaType,String template,java.util.List<Parameter> parameters){}\n")
                    .append("public record Parameter(String name,String type,boolean required,boolean hasDefault,String defaultValue){}\n")
                    .append("public record StaticType(String typeSignature,java.util.List<StaticMember> members){}\n")
                    .append("public record StaticMember(String name,String kind,java.util.List<String> argumentTypes,String returnType,String javaAccess){}\n")
                    .append("public record EntryPoint(String templatePath,String modelType,java.util.List<Root> roots){}\n")
                    .append("public record Root(String name,String type,boolean required){}\n")
                    .append("private ").append(className).append("(){}\n}\n");
        }
    }

    /**
     * The declared type with its type parameters and their bounds, such as {@code example.Page<T extends
     * example.Item>}, so validation can read a member of type {@code T} on a raw or wildcard use.
     */
    /**
     * How generated code may read {@code member} directly: the Java member the generated accessor calls
     * ({@code name()} or {@code name}), or an empty string when it must go through the accessor. Types that
     * the runtime reads by special rules (maps, map entries, character sequences) are left out, as are
     * generic types, whose properties a compiled renderer reads through their accessor.
     */
    private String javaAccess(AccessorModelBuilder.AccessorModel model, AccessorModelBuilder.AccessorMember member) {
        if (member.kind() != AccessorModelBuilder.Kind.PROPERTY || !model.type().getTypeParameters().isEmpty()
                || readBySpecialRules(model.type())) {
            return "";
        }
        ElementKind kind = member.element().getKind();
        String name = member.element().getSimpleName().toString();
        return kind == ElementKind.METHOD || kind == ElementKind.RECORD_COMPONENT ? name + "()" : name;
    }

    private boolean readBySpecialRules(TypeElement type) {
        for (String special : new String[] {"java.util.Map", "java.util.Map.Entry", "java.lang.CharSequence"}) {
            TypeElement element = elements.getTypeElement(special);
            if (element != null && types.isAssignable(types.erasure(type.asType()), types.erasure(element.asType()))) {
                return true;
            }
        }
        return false;
    }

    static String typeSignature(TypeElement type) {
        List<? extends TypeParameterElement> parameters = type.getTypeParameters();
        if (parameters.isEmpty()) {
            return type.getQualifiedName().toString();
        }
        StringBuilder result = new StringBuilder(type.getQualifiedName()).append('<');
        for (int index = 0; index < parameters.size(); index++) {
            TypeParameterElement parameter = parameters.get(index);
            if (index != 0) result.append(',');
            result.append(parameter.getSimpleName());
            List<? extends TypeMirror> bounds = parameter.getBounds().stream()
                    .filter(bound -> !bound.toString().equals("java.lang.Object"))
                    .toList();
            for (int bound = 0; bound < bounds.size(); bound++) {
                result.append(bound == 0 ? " extends " : " & ").append(bounds.get(bound));
            }
        }
        return result.append('>').toString();
    }

    private static String escape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
