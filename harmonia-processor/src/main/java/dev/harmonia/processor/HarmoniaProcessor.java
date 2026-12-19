package dev.harmonia.processor;

import dev.harmonia.api.Component;
import dev.harmonia.api.HarmoniaNativeAccess;
import dev.harmonia.api.Parameter;
import dev.harmonia.api.TemplateEntryPoint;
import dev.harmonia.processor.access.AccessorGenerator;
import dev.harmonia.processor.access.AccessorModelBuilder;
import dev.harmonia.processor.access.AccessorRegistryGenerator;
import dev.harmonia.processor.model.ComponentDeclaration;
import dev.harmonia.processor.model.EntryPointDeclaration;
import dev.harmonia.processor.model.ParameterDeclaration;
import dev.harmonia.processor.model.RootVariableDeclaration;
import dev.harmonia.processor.registry.DeclarationRegistryGenerator;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.annotation.processing.AbstractProcessor;
import javax.annotation.processing.RoundEnvironment;
import javax.annotation.processing.SupportedAnnotationTypes;
import javax.annotation.processing.SupportedOptions;
import javax.lang.model.SourceVersion;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.ArrayType;
import javax.lang.model.type.DeclaredType;
import javax.lang.model.type.MirroredTypesException;
import javax.lang.model.type.TypeKind;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.type.TypeVariable;
import javax.lang.model.type.WildcardType;
import javax.tools.Diagnostic;

/**
 * Collects Harmonia model declarations and generates the accessors and build-time registries
 * needed by template validation.
 */
@SupportedAnnotationTypes({
        "dev.harmonia.api.Component",
        "dev.harmonia.api.Parameter",
        "dev.harmonia.api.HarmoniaNativeAccess",
        "dev.harmonia.api.TemplateEntryPoint"
})
@SupportedOptions({"harmonia.moduleId", "harmonia.declarationRegistryName"})
public final class HarmoniaProcessor extends AbstractProcessor {
    private final Map<String, TypeElement> models = new LinkedHashMap<>();
    private final List<ComponentDeclaration> declarations = new ArrayList<>();
    private final List<EntryPointDeclaration> entryPoints = new ArrayList<>();
    private boolean generated;

    /** Returns the oldest Java source level supported by generated accessors. */
    @Override
    public SourceVersion getSupportedSourceVersion() {
        return SourceVersion.RELEASE_17;
    }

    /**
     * Collects annotated declarations across processing rounds and emits generated sources once.
     *
     * @param annotations annotation types present in this round
     * @param round the current annotation-processing round
     * @return {@code false}, leaving annotations available to other processors
     */
    @Override
    public boolean process(Set<? extends TypeElement> annotations, RoundEnvironment round) {
        if (round.processingOver()) return false;
        for (Element element : round.getElementsAnnotatedWith(Component.class)) collectComponent(element);
        for (Element element : round.getElementsAnnotatedWith(HarmoniaNativeAccess.class)) collectNativeTypes(element);
        for (Element element : round.getElementsAnnotatedWith(TemplateEntryPoint.class)) collectEntryPoint(element);
        if (!generated) {
            generated = true;
            try {
                generate();
            } catch (IOException exception) {
                error(null, "HARMONIA_GENERATION", exception.getMessage());
            }
        }
        return false;
    }

    private void collectComponent(Element element) {
        if (!(element instanceof TypeElement type)) {
            error(element, "HARMONIA_COMPONENT", "@Component can only annotate a type");
            return;
        }
        Component component = type.getAnnotation(Component.class);
        if (!visible(type)) error(type, "HARMONIA_COMPONENT", "component type must be public and accessible");
        if (!component.name().matches("[A-Za-z][A-Za-z0-9-]*")) error(type, "HARMONIA_COMPONENT", "invalid component name");
        if (component.template().isBlank()) error(type, "HARMONIA_COMPONENT", "template must not be blank");
        if (declarations.stream().anyMatch(declaration -> declaration.name().equals(component.name()))) {
            error(type, "HARMONIA_COMPONENT", "duplicate component name " + component.name());
            return;
        }
        List<ParameterDeclaration> parameters = parameters(type);
        declarations.add(new ComponentDeclaration(component.name(), type.getQualifiedName().toString(), component.template(), parameters));
    }

    private List<ParameterDeclaration> parameters(TypeElement type) {
        List<ParameterDeclaration> parameters = new ArrayList<>();
        for (Element member : type.getEnclosedElements()) {
            if (type.getKind() == ElementKind.RECORD && member.getKind() != ElementKind.RECORD_COMPONENT) {
                continue;
            }
            Parameter annotation = member.getAnnotation(Parameter.class);
            if (member.getKind() == ElementKind.CONSTRUCTOR) {
                if (type.getKind() == ElementKind.RECORD) {
                    continue;
                }
                for (VariableElement argument : ((ExecutableElement) member).getParameters()) {
                    Parameter parameter = argument.getAnnotation(Parameter.class);
                    if (parameter != null) addParameter(parameters, argument, argument.asType(), argument.getSimpleName().toString(), parameter);
                }
                continue;
            }
            if (annotation == null) continue;
            TypeMirror memberType;
            String fallback;
            if (member.getKind() == ElementKind.FIELD || member.getKind() == ElementKind.RECORD_COMPONENT) {
                memberType = member.asType();
                fallback = member.getSimpleName().toString();
            } else if (member.getKind() == ElementKind.METHOD) {
                ExecutableElement method = (ExecutableElement) member;
                if (!method.getParameters().isEmpty()) {
                    error(member, "HARMONIA_PARAMETER", "parameter methods must not accept arguments");
                    continue;
                }
                memberType = method.getReturnType();
                fallback = property(method.getSimpleName().toString());
            } else {
                error(member, "HARMONIA_PARAMETER", "unsupported parameter declaration");
                continue;
            }
            addParameter(parameters, member, memberType, fallback, annotation);
        }
        return List.copyOf(parameters);
    }

    private void addParameter(
            List<ParameterDeclaration> parameters, Element source, TypeMirror type, String fallback, Parameter annotation) {
        String name = annotation.name().isBlank() ? fallback : annotation.name();
        if (!name.matches("[A-Za-z_][A-Za-z0-9_-]*")) error(source, "HARMONIA_PARAMETER", "invalid parameter name");
        if (parameters.stream().anyMatch(parameter -> parameter.name().equals(name))) {
            error(source, "HARMONIA_PARAMETER", "duplicate parameter name " + name);
            return;
        }
        if (annotation.hasDefault() && annotation.required()) error(source, "HARMONIA_PARAMETER", "required parameter cannot have a default");
        if (!annotation.hasDefault() && !annotation.defaultValue().isEmpty()) error(source, "HARMONIA_PARAMETER", "defaultValue requires hasDefault=true");
        if (annotation.hasDefault() && !literal(annotation.defaultValue(), type)) error(source, "HARMONIA_PARAMETER", "default value is incompatible with " + type);
        parameters.add(new ParameterDeclaration(name, type.toString(), annotation.required(), annotation.hasDefault(), annotation.defaultValue()));
        discoverModelTypes(type);
    }

    private void collectNativeTypes(Element element) {
        try {
            for (Class<?> value : element.getAnnotation(HarmoniaNativeAccess.class).value()) {
                TypeElement type = processingEnv.getElementUtils().getTypeElement(value.getCanonicalName());
                if (type != null) discoverModelTypes(type.asType());
            }
        } catch (MirroredTypesException exception) {
            for (TypeMirror mirror : exception.getTypeMirrors()) {
                Element type = processingEnv.getTypeUtils().asElement(mirror);
                if (type instanceof TypeElement typeElement) discoverModelTypes(typeElement.asType());
            }
        }
    }

    private void collectEntryPoint(Element element) {
            if (!(element instanceof TypeElement type)) {
                error(element, "HARMONIA_ENTRY_POINT", "@TemplateEntryPoint can only annotate a type");
                return;
            }
            TemplateEntryPoint annotation = type.getAnnotation(TemplateEntryPoint.class);
            String template = annotation.template();
            if (!visible(type)) {
                error(type, "HARMONIA_ENTRY_POINT", "entry-point model must be public and accessible");
            }
            if (template.isBlank()) {
                error(type, "HARMONIA_ENTRY_POINT", "template must not be blank");
                return;
            }
            if (entryPoints.stream().anyMatch(entryPoint -> entryPoint.templatePath().equals(template))) {
                error(type, "HARMONIA_ENTRY_POINT", "duplicate template ownership " + template);
                return;
            }
            AccessorModelBuilder.AccessorModel model =
                    new AccessorModelBuilder(processingEnv.getElementUtils()).build(type);
            List<RootVariableDeclaration> roots = model.members().stream()
                    .filter(member -> member.kind() == AccessorModelBuilder.Kind.PROPERTY)
                    .map(member -> new RootVariableDeclaration(
                            member.name(), member.returnType().toString(), true))
                    .toList();
            entryPoints.add(new EntryPointDeclaration(
                    template, type.getQualifiedName().toString(), roots));
            addModel(type);
            for (AccessorModelBuilder.AccessorMember member : model.members()) {
                if (member.kind() == AccessorModelBuilder.Kind.PROPERTY) {
                    discoverModelTypes(member.returnType());
            }
        }
    }

    private void addModel(TypeElement type) {
        if (!visible(type)) {
            error(type, "HARMONIA_ACCESSOR", "model type must be public and accessible");
            return;
        }
        if (models.putIfAbsent(type.getQualifiedName().toString(), type) != null) return;
        AccessorModelBuilder.AccessorModel model = new AccessorModelBuilder(processingEnv.getElementUtils()).build(type);
        for (AccessorModelBuilder.AccessorMember member : model.members()) {
            discoverModelTypes(member.returnType());
        }
    }

    private void discoverModelTypes(TypeMirror type) {
        if (type.getKind() == TypeKind.ARRAY) {
            discoverModelTypes(((ArrayType) type).getComponentType());
            return;
        }
        if (type.getKind() == TypeKind.DECLARED) {
            DeclaredType declared = (DeclaredType) type;
            for (TypeMirror argument : declared.getTypeArguments()) discoverModelTypes(argument);
            Element element = declared.asElement();
            if (element instanceof TypeElement typeElement
                    && !typeElement.getQualifiedName().toString().startsWith("java.")) {
                addModel(typeElement);
            }
            return;
        }
        if (type.getKind() == TypeKind.WILDCARD) {
            WildcardType wildcard = (WildcardType) type;
            if (wildcard.getExtendsBound() != null) discoverModelTypes(wildcard.getExtendsBound());
            if (wildcard.getSuperBound() != null) discoverModelTypes(wildcard.getSuperBound());
            return;
        }
        if (type.getKind() == TypeKind.TYPEVAR) {
            TypeMirror bound = ((TypeVariable) type).getUpperBound();
            if (bound.getKind() != TypeKind.NULL) discoverModelTypes(bound);
        }
    }

    private void generate() throws IOException {
        AccessorGenerator generator = new AccessorGenerator(processingEnv.getFiler());
        AccessorModelBuilder builder = new AccessorModelBuilder(processingEnv.getElementUtils());
        List<AccessorModelBuilder.AccessorModel> staticModels = models.values().stream()
                .sorted(Comparator.comparing(value -> value.getQualifiedName().toString()))
                .map(builder::build)
                .toList();
        List<String> accessors = new ArrayList<>();
        for (AccessorModelBuilder.AccessorModel model : staticModels) {
            accessors.add(generator.generate(model));
        }
        String declarationRegistry = declarationRegistryName(processingEnv.getOptions());
        String accessorRegistry = declarationRegistry.replace(
                "HarmoniaComponentDeclarationRegistry", "HarmoniaModelAccessors");
        String registry = new AccessorRegistryGenerator(processingEnv.getFiler()).generate(accessors, accessorRegistry);
        String module = processingEnv.getOptions().getOrDefault(
                "harmonia.moduleId",
                models.isEmpty() ? "unnamed" : processingEnv.getElementUtils().getPackageOf(
                        models.values().iterator().next()).getQualifiedName().toString());
        new DeclarationRegistryGenerator(
                processingEnv.getFiler(), processingEnv.getElementUtils(), processingEnv.getTypeUtils()).generate(
                module, declarations, staticModels, entryPoints, registry, declarationRegistry);
    }

    /** Explicit name wins; otherwise it is derived from the module ID, matching the build plugins. */
    static String declarationRegistryName(java.util.Map<String, String> options) {
        String explicit = options.get("harmonia.declarationRegistryName");
        if (explicit != null && !explicit.isBlank()) {
            return explicit;
        }
        StringBuilder result = new StringBuilder("HarmoniaComponentDeclarationRegistry");
        String moduleId = options.get("harmonia.moduleId");
        if (moduleId != null) {
            for (String part : moduleId.replaceAll("[^A-Za-z0-9]+", " ").trim().split(" +")) {
                if (!part.isEmpty()) {
                    result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
                }
            }
        }
        return result.toString();
    }

    private static String property(String method) {
        if (method.startsWith("get") && method.length() > 3) return Character.toLowerCase(method.charAt(3)) + method.substring(4);
        if (method.startsWith("is") && method.length() > 2) return Character.toLowerCase(method.charAt(2)) + method.substring(3);
        return method;
    }

    private static boolean literal(String value, TypeMirror type) {
        String name = type.toString();
        try {
            return switch (name) {
                case "boolean", "java.lang.Boolean" -> value.equals("true") || value.equals("false");
                case "byte", "java.lang.Byte" -> { Byte.parseByte(value); yield true; }
                case "short", "java.lang.Short" -> { Short.parseShort(value); yield true; }
                case "int", "java.lang.Integer" -> { Integer.parseInt(value); yield true; }
                case "long", "java.lang.Long" -> { Long.parseLong(value); yield true; }
                case "float", "java.lang.Float" -> { Float.parseFloat(value); yield true; }
                case "double", "java.lang.Double" -> { Double.parseDouble(value); yield true; }
                default -> name.equals("java.lang.String") || name.equals("String");
            };
        } catch (NumberFormatException ignored) {
            return false;
        }
    }

    private static boolean visible(TypeElement type) {
        Element current = type;
        while (current != null && current.getKind() != ElementKind.PACKAGE) {
            if (!current.getModifiers().contains(Modifier.PUBLIC)) return false;
            current = current.getEnclosingElement();
        }
        return true;
    }

    private void error(Element element, String code, String message) {
        processingEnv.getMessager().printMessage(Diagnostic.Kind.ERROR, code + ": " + message, element);
    }
}
