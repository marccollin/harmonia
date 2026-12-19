package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.buildtools.typed.CurrentDeclarations;
import dev.harmonia.buildtools.typed.LegacyDeclarations;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** The processor's record of how properties are read in Java reaches the generated renderers through discovery. */
class TypedRegistryGenerationTest {
    @Test
    void currentDeclarationsGiveTypedReads(@TempDir Path directory) throws IOException {
        String renderer = generate(directory, CurrentDeclarations.class.getName());

        assertTrue(renderer.contains("getClass() == dev.harmonia.buildtools.typed.TypedModels.Line.class"), renderer);
        assertTrue(renderer.contains("((dev.harmonia.buildtools.typed.TypedModels.Line) v0).name()"), renderer);
    }

    @Test
    void declarationsFromOlderProcessorsStillGenerateWithoutTypedReads(@TempDir Path directory) throws IOException {
        String renderer = generate(directory, LegacyDeclarations.class.getName());

        assertTrue(renderer.contains("rt.read("), renderer);
        assertFalse(renderer.contains("TypedModels"), renderer);
    }

    private static String generate(Path directory, String declarationRegistryClass) throws IOException {
        Path templates = Files.createDirectories(directory.resolve("templates"));
        Files.writeString(templates.resolve("page.html"), "<p comp:text=\"${line.name}\">x</p>");
        Path snapshot = directory.resolve("discovery.bin");
        RegistryDiscovery.discover(declarationRegistryClass, snapshot);
        Path sources = directory.resolve("sources");
        new RegistryGenerator(new RegistryGenerator.Request(
                "test", 1, 1, List.of(templates), snapshot, sources, directory.resolve("services"), 100),
                message -> { }).generate();
        try (Stream<Path> files = Files.walk(sources)) {
            Path renderer = files.filter(path -> path.getFileName().toString().matches("Harmonia.*Compiled\\d+\\.java"))
                    .findFirst().orElseThrow();
            return Files.readString(renderer);
        }
    }
}
