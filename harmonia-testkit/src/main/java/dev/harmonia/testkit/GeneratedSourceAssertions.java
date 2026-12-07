package dev.harmonia.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.Objects;

public final class GeneratedSourceAssertions {
    private GeneratedSourceAssertions() {
    }

    public static void assertDeterministic(String first, String second) {
        assertEquals(Objects.requireNonNull(first, "first"), Objects.requireNonNull(second, "second"));
    }

    public static void assertContainsDirectReference(String source, String binaryClassName) {
        Objects.requireNonNull(source, "source");
        Objects.requireNonNull(binaryClassName, "binaryClassName");
        assertTrue(source.contains(binaryClassName), () -> "Missing direct reference to " + binaryClassName);
    }
}
