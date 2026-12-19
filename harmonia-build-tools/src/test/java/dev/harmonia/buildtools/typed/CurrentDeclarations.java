package dev.harmonia.buildtools.typed;

import java.util.List;

/** A declaration registry in the current format, which records how each property is read in Java. */
public final class CurrentDeclarations {
    public static final String MODULE_ID = "test";
    public static final String ACCESSORS = "";

    private CurrentDeclarations() {
    }

    public record Declaration(String name, String javaType, String template, List<Parameter> parameters) {
    }

    public record Parameter(String name, String type, boolean required, boolean hasDefault, String defaultValue) {
    }

    public record StaticType(String typeSignature, List<StaticMember> members) {
    }

    public record StaticMember(String name, String kind, List<String> argumentTypes, String returnType, String javaAccess) {
    }

    public record EntryPoint(String templatePath, String modelType, List<Root> roots) {
    }

    public record Root(String name, String type, boolean required) {
    }

    public static List<Declaration> declarations() {
        return List.of();
    }

    public static List<StaticType> staticTypes() {
        return List.of(new StaticType(TypedModels.LINE, List.of(new StaticMember("name", "PROPERTY", List.of(), "java.lang.String", "name()"))));
    }

    public static List<EntryPoint> entryPoints() {
        return List.of(new EntryPoint("page.html", "test.Page", List.of(new Root("line", TypedModels.LINE, true))));
    }
}
