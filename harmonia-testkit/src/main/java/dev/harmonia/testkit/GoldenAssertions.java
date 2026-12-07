package dev.harmonia.testkit;

import static org.junit.jupiter.api.Assertions.assertEquals;

public final class GoldenAssertions {
    private GoldenAssertions() {
    }

    public static void assertNormalizedEquals(String expected, String actual) {
        assertEquals(normalize(expected), normalize(actual));
    }

    private static String normalize(String value) {
        return value.replace("\r\n", "\n").stripTrailing();
    }
}
