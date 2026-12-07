package dev.harmonia.conformance;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.nio.file.Files;
import java.nio.file.Path;
import org.junit.jupiter.api.Test;

final class ComponentRenderingTest {
    @Test
    void typed_component_fixture_is_present() throws Exception {
        assertTrue(Files.readString(Path.of("src/main/resources/us2/component.html")).contains("comp:card"));
    }
}
