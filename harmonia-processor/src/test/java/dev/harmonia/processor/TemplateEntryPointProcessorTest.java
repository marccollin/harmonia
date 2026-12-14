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

final class TemplateEntryPointProcessorTest {
    @Test
    void generates_record_getter_and_generic_root_contracts() throws IOException {
        Compilation result = compile("""
                package fixture;
                import dev.harmonia.api.TemplateEntryPoint;
                @TemplateEntryPoint(template="views/store.html")
                public record StoreView(java.util.List<Product> products, User user) {
                  public record Product(String name) {}
                  public record User(String name) {}
                  public String getTitle() { return "Store"; }
                }
                """);

        assertTrue(result.success());
        String generated = Files.readString(result.output().resolve(
                "dev/harmonia/generated/HarmoniaComponentDeclarationRegistry.java"));
        assertTrue(generated.contains("new EntryPoint(\"views/store.html\",\"fixture.StoreView\""));
        assertTrue(generated.contains("new Root(\"products\",\"java.util.List<fixture.StoreView.Product>\",true)"));
        assertTrue(generated.contains("new Root(\"title\",\"java.lang.String\",true)"));
        assertTrue(generated.contains("new Root(\"user\",\"fixture.StoreView.User\",true)"));
    }

    @Test
    void rejects_duplicate_template_ownership_and_inaccessible_models() throws IOException {
        Compilation duplicate = compile("""
                package fixture;
                import dev.harmonia.api.TemplateEntryPoint;
                @TemplateEntryPoint(template="views/store.html") public record StoreView(String name) {}
                @TemplateEntryPoint(template="views/store.html") record HiddenView(String name) {}
                """);
        assertFalse(duplicate.success());

        Compilation inaccessible = compile("""
                package fixture;
                import dev.harmonia.api.TemplateEntryPoint;
                @TemplateEntryPoint(template="views/hidden.html")
                record StoreView(String name) {}
                """);
        assertFalse(inaccessible.success());
    }

    private static Compilation compile(String source) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Path output = Path.of("build", "entry-point-processor-test");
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
            return new Compilation(Boolean.TRUE.equals(task.call()), output);
        }
    }

    private record Compilation(boolean success, Path output) {
    }

    private static final class Source extends SimpleJavaFileObject {
        private final String source;

        private Source(String source) {
            super(URI.create("string:///fixture/StoreView.java"), Kind.SOURCE);
            this.source = source;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return source;
        }
    }
}
