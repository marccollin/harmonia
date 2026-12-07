package dev.harmonia.forms;

import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import org.junit.jupiter.api.Test;

final class FormDependencyTest {
    @Test
    void form_library_has_no_framework_or_request_binding_imports() throws IOException {
        List<String> forbiddenImports = List.of(
                "import org.springframework",
                "import io.quarkus",
                "import io.micronaut",
                "import jakarta.servlet",
                "import javax.servlet",
                "import org.springframework.web.bind",
                "import jakarta.ws.rs");

        try (var paths = Files.walk(Path.of("src/main/java"))) {
            for (Path path : paths.filter(candidate -> candidate.toString().endsWith(".java")).toList()) {
                String source = Files.readString(path);
                for (String forbidden : forbiddenImports) {
                    assertFalse(source.contains(forbidden), () -> path + " imports " + forbidden);
                }
            }
        }
    }
}
