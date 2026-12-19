package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.buildtools.typed.CurrentDeclarations;
import dev.harmonia.buildtools.typed.LegacyDeclarations;
import dev.harmonia.buildtools.typed.TypedModels;
import java.io.IOException;
import java.net.URISyntaxException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The processor's record of how properties are read in Java reaches the generated renderers through discovery. */
class TypedRegistryGenerationTest {
    @Test
    void currentDeclarationsGiveTypedReads(@TempDir Path directory) throws IOException {
        List<String> messages = new ArrayList<>();
        String renderer = generate(directory, CurrentDeclarations.class.getName(), List.of(modelClasses()), messages);

        assertTrue(messages.stream().noneMatch(message -> message.contains("direct property reads")), messages.toString());
        assertTrue(renderer.contains("getClass() == dev.harmonia.buildtools.typed.TypedModels.Line.class"), renderer);
        assertTrue(renderer.contains("((dev.harmonia.buildtools.typed.TypedModels.Line) v0).name()"), renderer);
    }

    @Test
    void declarationsFromOlderProcessorsStillGenerateWithoutTypedReads(@TempDir Path directory) throws IOException {
        String renderer = generate(directory, LegacyDeclarations.class.getName(), List.of(modelClasses()), new ArrayList<>());

        assertTrue(renderer.contains("rt.read("), renderer);
        assertFalse(renderer.contains("TypedModels"), renderer);
    }

    @Test
    void rendererThatDoesNotCompileWithDirectReadsIsRegeneratedWithoutThem(@TempDir Path directory) throws IOException {
        List<String> messages = new ArrayList<>();
        // Without the application classpath the trial compilation cannot see the model classes.
        String renderer = generate(directory, CurrentDeclarations.class.getName(), List.of(), messages);

        assertTrue(renderer.contains("rt.read("), renderer);
        assertFalse(renderer.contains("TypedModels"), renderer);
        assertTrue(messages.stream().anyMatch(message -> message.contains("page.html")
                && message.contains("generated without them")), messages.toString());
    }

    @Test
    void trialCompilationBlamesOnlyTheRenderersThatFail() throws IOException {
        Map<String, String> sources = new LinkedHashMap<>();
        sources.put("Good", "package gen; public class Good { String name() { return \"x\"; } }");
        sources.put("Bad", "package gen; public class Bad { Missing value; }");
        sources.put("AlsoGood", "package gen; public class AlsoGood { }");

        Map<String, String> problems = RegistryGenerator.trialCompile(sources, List.of());

        assertEquals(List.of("Bad"), List.copyOf(problems.keySet()), problems.toString());
        assertTrue(problems.get("Bad").contains("Missing"), problems.toString());
    }

    private static Path modelClasses() {
        try {
            return Path.of(TypedModels.class.getProtectionDomain().getCodeSource().getLocation().toURI());
        } catch (URISyntaxException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static String generate(Path directory, String declarationRegistryClass, List<Path> classpath,
            List<String> messages) throws IOException {
        Path templates = Files.createDirectories(directory.resolve("templates"));
        Files.writeString(templates.resolve("page.html"), "<p comp:text=\"${line.name}\">x</p>");
        Path snapshot = directory.resolve("discovery.bin");
        RegistryDiscovery.discover(declarationRegistryClass, snapshot);
        Path sources = directory.resolve("sources");
        new RegistryGenerator(new RegistryGenerator.Request(
                "test", 1, 1, List.of(templates), snapshot, sources, directory.resolve("services"), 100, classpath),
                messages::add).generate();
        try (Stream<Path> files = Files.walk(sources)) {
            Path renderer = files.filter(path -> path.getFileName().toString().matches("Harmonia.*Compiled\\d+\\.java"))
                    .findFirst().orElseThrow();
            return Files.readString(renderer);
        }
    }
}
