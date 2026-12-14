package dev.harmonia.processor;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.net.URI;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import dev.harmonia.api.access.ModelAccessor;
import dev.harmonia.api.access.ModelAccessorRegistry;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.SimpleJavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;

final class ComponentDeclarationProcessorTest {
    @Test
    void generates_stable_declarations_and_direct_accessors() throws IOException {
        Compilation result = compile("""
                package fixture;
                import dev.harmonia.api.*;
                @Component(name="card", template="card.html")
                public class Card {
                  @Parameter(name="profile") public Profile profile;
                  public static final class Profile {
                    public String getTitle() { return "title"; }
                    @TemplateCallable public String greeting(String value) { return value + getTitle(); }
                  }
                }""");
        assertTrue(result.success());
        assertTrue(Files.exists(result.output().resolve("dev/harmonia/generated/HarmoniaComponentDeclarationRegistry.java")));
        assertTrue(Files.list(result.output().resolve("dev/harmonia/generated"))
                .anyMatch(path -> path.getFileName().toString().startsWith("HarmoniaAccessor_")));
    }

    @Test
    void rejects_duplicate_names_and_required_defaults() throws IOException {
        Compilation result = compile("""
                package fixture;
                import dev.harmonia.api.*;
                @Component(name="card", template="a.html") public class Card {
                  @Parameter(name="same") public String one;
                  @Parameter(name="same") public String two;
                  @Parameter(required=true, hasDefault=true, defaultValue="value") public String invalid;
                  @Component(name="card", template="b.html") public static class Two {}
                }
                """);
        assertFalse(result.success());
    }

    @Test
    void excludes_object_and_mutator_methods_even_when_explicitly_annotated() throws IOException {
        Compilation result = compile("""
                package fixture;
                import dev.harmonia.api.*;
                @Component(name="card", template="card.html") public class Card {
                  @Parameter(name="profile") public Profile profile;
                  public static final class Profile {
                    @TemplateCallable public String greeting() { return "safe"; }
                    @TemplateCallable public String setName(String name) { return name; }
                    @TemplateCallable @Override public String toString() { return "forbidden"; }
                  }
                }""");
        assertTrue(result.success());
        String generated;
        try (var files = Files.walk(result.output())) {
            generated = files.filter(path -> path.getFileName().toString().startsWith("HarmoniaAccessor_")
                            && path.getFileName().toString().endsWith(".java"))
                    .map(path -> {
                        try {
                            return Files.readString(path);
                        } catch (IOException exception) {
                            throw new java.io.UncheckedIOException(exception);
                        }
                    })
                    .reduce("", String::concat);
        }
        assertTrue(generated.contains("greeting"));
        assertFalse(generated.contains("setName"));
        assertFalse(generated.contains("toString"));
    }

    @Test
    void generates_accessors_for_recursive_model_types_reachable_through_containers_and_returns() throws Exception {
        Compilation result = compile("""
                package fixture;
                import dev.harmonia.api.*;
                @HarmoniaNativeAccess({Card.NativeEnvelope.class})
                @Component(name="card", template="card.html")
                public class Card {
                  @Parameter(name="customers") public java.util.List<Customer> customers;
                  @Parameter(name="customerArray") public Customer[] customerArray;
                  public static final class Customer {
                    public Address getAddress() { return new Address(); }
                    public java.util.List<? extends Address> getPreviousAddresses() { return java.util.List.of(); }
                  }
                  public static final class Address {
                    public Customer getCustomer() { return new Customer(); }
                  }
                  public static final class NativeEnvelope {
                    public Address getAddress() { return new Address(); }
                  }
                }""");

        assertTrue(result.success());
        try (URLClassLoader loader = new URLClassLoader(
                new URL[] {result.output().toUri().toURL()}, getClass().getClassLoader())) {
            ModelAccessorRegistry accessors = (ModelAccessorRegistry) loader
                    .loadClass("dev.harmonia.generated.HarmoniaModelAccessors")
                    .getConstructor()
                    .newInstance();
            assertTrue(accessors.find(loader.loadClass("fixture.Card$Customer")).isPresent());
            assertTrue(accessors.find(loader.loadClass("fixture.Card$Address")).isPresent());
            assertTrue(accessors.find(loader.loadClass("fixture.Card$NativeEnvelope")).isPresent());
            Object customer = loader.loadClass("fixture.Card$Customer").getConstructor().newInstance();
            ModelAccessor customerAccessor = accessors.find(customer.getClass()).orElseThrow();
            int address = customerAccessor.members().stream()
                    .filter(member -> member.name().equals("address"))
                    .findFirst().orElseThrow().id();
            Object nestedAddress = customerAccessor.read(customer, address).value();
            ModelAccessor addressAccessor = accessors.find(nestedAddress.getClass()).orElseThrow();
            int nestedCustomer = addressAccessor.members().stream()
                    .filter(member -> member.name().equals("customer"))
                    .findFirst().orElseThrow().id();
            assertEquals("fixture.Card$Customer", addressAccessor.read(nestedAddress, nestedCustomer).value()
                    .getClass().getName());
        }
        String generated = generatedSources(result.output());
        assertTrue(generated.contains("value.getAddress()"));
        assertTrue(generated.contains("value.getCustomer()"));
    }

    private static String generatedSources(Path output) throws IOException {
        try (var files = Files.walk(output.resolve("dev/harmonia/generated"))) {
            return files.filter(path -> path.getFileName().toString().startsWith("HarmoniaAccessor_")
                            && path.getFileName().toString().endsWith(".java"))
                    .map(path -> {
                        try {
                            return Files.readString(path);
                        } catch (IOException exception) {
                            throw new java.io.UncheckedIOException(exception);
                        }
                    })
                    .reduce("", String::concat);
        }
    }

    private static Compilation compile(String source) throws IOException {
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        Path output = Path.of("build", "processor-test-output");
        if (Files.exists(output)) {
            try (var paths = Files.walk(output)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) Files.delete(path);
            }
        }
        Files.createDirectories(output);
        try (StandardJavaFileManager manager = compiler.getStandardFileManager(null, null, null)) {
            JavaCompiler.CompilationTask task = compiler.getTask(
                    null, manager, null,
                    List.of("-classpath", System.getProperty("java.class.path"), "-d", output.toString(), "-s", output.toString(),
                            "-Aharmonia.moduleId=fixture:test",
                            "-Aharmonia.declarationRegistryName=HarmoniaComponentDeclarationRegistry"),
                    null, List.of(new Source(source)));
            task.setProcessors(List.of(new HarmoniaProcessor()));
            Boolean result = task.call();
            return new Compilation(Boolean.TRUE.equals(result), output);
        }
    }

    private record Compilation(boolean success, Path output) {
    }

    private static final class Source extends SimpleJavaFileObject {
        private final String text;

        private Source(String text) {
            super(URI.create("string:///fixture/Card.java"), Kind.SOURCE);
            this.text = text;
        }

        @Override
        public CharSequence getCharContent(boolean ignoreEncodingErrors) {
            return text;
        }
    }
}
