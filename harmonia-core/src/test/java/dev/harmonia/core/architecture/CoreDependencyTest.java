package dev.harmonia.core.architecture;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

final class CoreDependencyTest {
    private static final List<String> FORBIDDEN_IMPORTS =
            List.of("org.springframework.", "io.quarkus.", "io.micronaut.");
    private static final List<String> FORBIDDEN_RUNTIME_APIS = List.of(
            "ServiceLoader",
            "Class.forName",
            "java.lang.reflect",
            "core.descriptor",
            "JsonParser",
            "ComponentDescriptorJson");

    @Test
    void coreSourcesDoNotImportFrameworkApis() throws IOException {
        forEachCoreSource((path, source) -> {
            for (String forbiddenImport : FORBIDDEN_IMPORTS) {
                assertFalse(
                        source.contains("import " + forbiddenImport),
                        () -> path + " imports framework API " + forbiddenImport);
            }
        });
    }

    @Test
    void coreSourcesDoNotDiscoverOrParseRegistriesAtRuntime() throws IOException {
        forEachCoreSource((path, source) -> {
            for (String forbiddenApi : FORBIDDEN_RUNTIME_APIS) {
                assertFalse(
                        source.contains(forbiddenApi),
                        () -> path + " contains forbidden runtime registry mechanism " + forbiddenApi);
            }
        });
    }

    private static void forEachCoreSource(SourceAssertion assertion) throws IOException {
        Path sourceRoot = Path.of("src/main/java");
        if (!Files.exists(sourceRoot)) {
            return;
        }

        try (var paths = Files.walk(sourceRoot)) {
            for (Path path : paths.filter(candidate -> candidate.toString().endsWith(".java")).toList()) {
                assertion.check(path, Files.readString(path));
            }
        }
    }

    @FunctionalInterface
    private interface SourceAssertion {
        void check(Path path, String source);
    }
}
