package dev.harmonia.core.source;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

final class SourceResourceTest {
    @ParameterizedTest
    @ValueSource(strings = {"..", "a/..", "../a", "a/../b", "a\\..", "/a/.."})
    void rejects_parent_traversal_segments(String path) {
        assertThrows(IllegalArgumentException.class,
                () -> SourceResource.of(path, "x", ResourceOrigin.APPLICATION, null));
    }

    @ParameterizedTest
    @ValueSource(strings = {"a/b.html", "a..b/c.html", "..a/b.html"})
    void accepts_names_that_merely_contain_dots(String path) {
        assertDoesNotThrow(() -> SourceResource.of(path, "x", ResourceOrigin.APPLICATION, null));
    }
}
