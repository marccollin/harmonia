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
