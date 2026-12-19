package dev.harmonia.processor;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.List;
import javax.tools.JavaCompiler;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

final class StaticTypeMetadataProcessorTest {
    @Test
    void static_metadata_matches_generated_runtime_visibility() throws IOException {
        Path output = compile("""
                package fixture;
                import dev.harmonia.api.*;
                @Component(name="card", template="card.html")
                public record Card(@Parameter Product product) {
                  public record Product(String name) {
                    @TemplateCallable public String format(String prefix) { return prefix + name; }
                    public String hidden(String prefix) { return prefix + name; }
                    public Product get(int index) { return this; }
                  }
                }
                """);

        String declarations = Files.readString(
                output.resolve("dev/harmonia/generated/HarmoniaComponentDeclarationRegistry.java"));
        assertTrue(declarations.contains("new StaticType(\"fixture.Card.Product\""));
        assertTrue(declarations.contains("new StaticMember(\"name\",\"PROPERTY\""));
        assertTrue(declarations.contains("new StaticMember(\"format\",\"METHOD\""));
        assertTrue(declarations.contains("new StaticMember(\"[]\",\"INDEX\""));
        assertFalse(declarations.contains("\"hidden\",\"METHOD\""));
    }

    @Test
    void static_metadata_keeps_type_parameters_bounds_and_nested_arguments() throws IOException {
        Path output = compile("""
                package fixture;
                import dev.harmonia.api.*;
                import java.util.*;
                @Component(name="card", template="card.html")
                public record Card(@Parameter Map<String, List<Item>> groups,
                                   @Parameter Box<Item> box,
                                   @Parameter Ranked<Item> ranked) {
                  public record Item(String name) implements java.io.Serializable {}
                  public record Box<Content>(Content content, Map<String, List<Content>> byKey) {}
                  public record Ranked<T extends Item & java.io.Serializable>(T top) {}
                }
                """);

        String declarations = Files.readString(
                output.resolve("dev/harmonia/generated/HarmoniaComponentDeclarationRegistry.java"));
        assertTrue(declarations.contains(
                "\"java.util.Map<java.lang.String,java.util.List<fixture.Card.Item>>\""));
        assertTrue(declarations.contains("new StaticType(\"fixture.Card.Box<Content>\""));
        assertTrue(declarations.contains(
                "\"java.util.Map<java.lang.String,java.util.List<Content>>\""));
        assertTrue(declarations.contains(
                "new StaticType(\"fixture.Card.Ranked<T extends fixture.Card.Item & java.io.Serializable>\""));
        assertTrue(declarations.contains("new StaticType(\"fixture.Card.Item\""));
    }

    @Test
    void static_metadata_records_the_java_member_reading_each_property() throws IOException {
        Path output = compile("""
                package fixture;
                import dev.harmonia.api.*;
                import java.util.*;
                @Component(name="card", template="card.html")
                public record Card(@Parameter Line line, @Parameter Bean bean, @Parameter Box<Line> box,
                                   @Parameter Attributes attributes, @Parameter Label label) {
                  public record Line(String name) {
                    @TemplateCallable public String format(String prefix) { return prefix + name; }
                  }
                  public static class Bean {
                    public String code;
                    public String getTitle() { return ""; }
                    public boolean isActive() { return true; }
                  }
                  public record Box<T>(T content) {}
                  public static class Attributes extends HashMap<String, String> {
                    public String getKind() { return ""; }
                  }
                  public static final class Label implements CharSequence {
                    public String getText() { return ""; }
                    public int length() { return 0; }
                    public char charAt(int index) { return 'x'; }
                    public CharSequence subSequence(int start, int end) { return this; }
                  }
                }
                """);

        String declarations = Files.readString(
                output.resolve("dev/harmonia/generated/HarmoniaComponentDeclarationRegistry.java"));
        assertTrue(declarations.contains("String returnType,String javaAccess"), declarations);
        assertTrue(declarations.contains("new StaticMember(\"name\",\"PROPERTY\",java.util.List.of(),\"java.lang.String\",\"name()\")"), declarations);
        assertTrue(declarations.contains("new StaticMember(\"title\",\"PROPERTY\",java.util.List.of(),\"java.lang.String\",\"getTitle()\")"), declarations);
        assertTrue(declarations.contains("new StaticMember(\"active\",\"PROPERTY\",java.util.List.of(),\"boolean\",\"isActive()\")"), declarations);
        assertTrue(declarations.contains("new StaticMember(\"code\",\"PROPERTY\",java.util.List.of(),\"java.lang.String\",\"code\")"), declarations);
        assertTrue(declarations.contains("\"format\",\"METHOD\",java.util.List.of(\"java.lang.String\"),\"java.lang.String\",\"\")"),
                "callable methods are never read directly: " + declarations);
        assertTrue(declarations.contains("new StaticMember(\"content\",\"PROPERTY\",java.util.List.of(),\"T\",\"\")"),
                "generic types keep the accessor path: " + declarations);
        assertTrue(declarations.contains("new StaticMember(\"kind\",\"PROPERTY\",java.util.List.of(),\"java.lang.String\",\"\")"),
                "maps are read by special rules: " + declarations);
        assertTrue(declarations.contains("new StaticMember(\"text\",\"PROPERTY\",java.util.List.of(),\"java.lang.String\",\"\")"),
                "character sequences are read by special rules: " + declarations);
    }

    private static Path compile(String source) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Path output = Path.of("build", "static-metadata-processor-test");
        if (Files.exists(output)) {
            try (var paths = Files.walk(output)) {
                for (Path path : paths.sorted(Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        Files.createDirectories(output);
        try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, null)) {
            var task = compiler.getTask(
                    null,
                    manager,
                    null,
                    List.of(
                            "-classpath", System.getProperty("java.class.path"),
                            "-d", output.toString(),
                            "-s", output.toString(),
                            "-Aharmonia.moduleId=fixture:test",
                            "-Aharmonia.declarationRegistryName=HarmoniaComponentDeclarationRegistry"),
                    null,
                    List.of(new Source(source)));
            task.setProcessors(List.of(new HarmoniaProcessor()));
            assertTrue(Boolean.TRUE.equals(task.call()));
        }
        return output;
    }

    private static final class Source extends SimpleJavaFileObject {
        private final String source;

        private Source(String source) {
            super(URI.create("string:///fixture/Card.java"), Kind.SOURCE);
            this.source = source;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
        }
    }
}
