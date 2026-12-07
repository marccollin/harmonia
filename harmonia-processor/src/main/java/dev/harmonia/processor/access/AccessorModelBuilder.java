package dev.harmonia.processor.access;

import dev.harmonia.api.TemplateCallable;
import dev.harmonia.processor.HarmoniaProcessor;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.lang.model.element.Element;
import javax.lang.model.element.ElementKind;
import javax.lang.model.element.ExecutableElement;
import javax.lang.model.element.Modifier;
import javax.lang.model.element.RecordComponentElement;
import javax.lang.model.element.TypeElement;
import javax.lang.model.element.VariableElement;
import javax.lang.model.type.TypeMirror;
import javax.lang.model.util.Elements;

/** Finds only members that can be invoked directly by generated source. */
public final class AccessorModelBuilder {
    private final Elements elements;

    /**
     * Creates a model builder using compiler utilities to inspect inherited members.
     *
     * @param elements compiler utility for resolving members and overrides
     */
    public AccessorModelBuilder(Elements elements) {
        this.elements = elements;
    }

    /**
     * Collects readable properties, explicitly callable methods, and index access for a type.
     *
     * @param type model type being inspected
     * @return its members in deterministic order with stable per-model identifiers
     */
    public AccessorModel build(TypeElement type) {
        Map<String, AccessorMember> members = new LinkedHashMap<>();
        for (RecordComponentElement component : type.getRecordComponents()) {
            add(members, new AccessorMember(component.getSimpleName().toString(), Kind.PROPERTY, component, List.of(), component.asType()));
        }
        for (Element element : elements.getAllMembers(type)) {
            if (element.getKind() == ElementKind.FIELD && element.getModifiers().contains(Modifier.PUBLIC)
                    && !element.getModifiers().contains(Modifier.STATIC)) {
                add(members, new AccessorMember(element.getSimpleName().toString(), Kind.PROPERTY, element, List.of(), element.asType()));
            }
            if (element.getKind() == ElementKind.METHOD) {
                ExecutableElement method = (ExecutableElement) element;
                if (!eligible(method, type)) continue;
                String property = propertyName(method);
                if (property != null) {
                    add(members, new AccessorMember(property, Kind.PROPERTY, method, List.of(), method.getReturnType()));
                } else if (method.getAnnotation(TemplateCallable.class) != null) {
                    List<? extends VariableElement> parameters = method.getParameters();
                    List<TypeMirror> types = parameters.stream().map(VariableElement::asType).toList();
                    add(members, new AccessorMember(method.getSimpleName().toString(), Kind.METHOD, method, types, method.getReturnType()));
                } else if (method.getSimpleName().contentEquals("get") && method.getParameters().size() == 1) {
                    add(members, new AccessorMember("[]", Kind.INDEX, method,
                            List.of(method.getParameters().get(0).asType()), method.getReturnType()));
                }
            }
        }
        List<AccessorMember> ordered = new ArrayList<>(members.values());
        ordered.sort(Comparator.comparing(AccessorMember::name).thenComparing(member -> member.kind().name())
                .thenComparing(member -> member.arguments().toString()));
        for (int index = 0; index < ordered.size(); index++) ordered.set(index, ordered.get(index).withId(index));
        return new AccessorModel(type, ordered);
    }

    private boolean eligible(ExecutableElement method, TypeElement targetType) {
        return method.getModifiers().contains(Modifier.PUBLIC)
                && !method.getModifiers().contains(Modifier.STATIC)
                && !method.getModifiers().contains(Modifier.ABSTRACT)
                && method.getReturnType().getKind() != javax.lang.model.type.TypeKind.VOID
                && !method.getEnclosingElement().toString().equals(Object.class.getName())
                && !overridesObjectMethod(method, targetType)
                && !mutatorName(method.getSimpleName().toString());
    }

    private boolean overridesObjectMethod(ExecutableElement method, TypeElement targetType) {
        TypeElement object = elements.getTypeElement(Object.class.getName());
        return elements.getAllMembers(object).stream()
                .filter(ExecutableElement.class::isInstance)
                .map(ExecutableElement.class::cast)
                .anyMatch(objectMethod -> method.equals(objectMethod) || elements.overrides(method, objectMethod, targetType));
    }

    private static boolean mutatorName(String name) {
        return name.startsWith("set")
                || name.startsWith("add")
                || name.startsWith("remove")
                || name.startsWith("clear")
                || name.startsWith("put")
                || name.startsWith("delete")
                || name.startsWith("update")
                || name.startsWith("write")
                || name.startsWith("append")
                || name.startsWith("replace")
                || name.startsWith("mutate")
                || name.startsWith("increment")
                || name.startsWith("decrement");
    }

    private static String propertyName(ExecutableElement method) {
        if (!method.getParameters().isEmpty()) return null;
        String name = method.getSimpleName().toString();
        if (name.startsWith("get") && name.length() > 3) return decapitalize(name.substring(3));
        if (name.startsWith("is") && name.length() > 2 && method.getReturnType().toString().equals("boolean")) return decapitalize(name.substring(2));
        return null;
    }

    private static String decapitalize(String value) {
        return Character.toLowerCase(value.charAt(0)) + value.substring(1);
    }

    private static void add(Map<String, AccessorMember> members, AccessorMember member) {
        members.putIfAbsent(member.kind() + ":" + member.name() + ":" + member.arguments(), member);
    }

    /** Describes the source type and ordered members exposed through its generated accessor. */
    public record AccessorModel(TypeElement type, List<AccessorMember> members) {
        /**
         * Copies the member list to keep the model stable after construction.
         *
         * @param type source model type
         * @param members ordered members exposed by its accessor
         */
        public AccessorModel {
            members = List.copyOf(members);
        }
    }

    /** Describes one property, callable method, or index operation exposed to templates. */
    public record AccessorMember(
            String name, Kind kind, Element element, List<TypeMirror> arguments, TypeMirror returnType, int id) {
        AccessorMember(String name, Kind kind, Element element, List<TypeMirror> arguments, TypeMirror returnType) {
            this(name, kind, element, List.copyOf(arguments), returnType, -1);
        }
        /** Returns a copy carrying the identifier assigned by the model builder. */
        AccessorMember withId(int assignedId) {
            return new AccessorMember(name, kind, element, arguments, returnType, assignedId);
        }
    }

    /** The forms of model access supported by generated accessors. */
    public enum Kind {
        /** A readable property or field. */
        PROPERTY,
        /** An explicitly exposed callable method. */
        METHOD,
        /** A single-argument index operation. */
        INDEX
    }
}
