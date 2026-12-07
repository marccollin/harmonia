package dev.harmonia.testkit;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.Objects;

public final class FixtureLoader {
    private FixtureLoader() {
    }

    public static String read(Class<?> owner, String resourcePath) {
        Objects.requireNonNull(owner, "owner");
        Objects.requireNonNull(resourcePath, "resourcePath");
        try (InputStream input = owner.getResourceAsStream(resourcePath)) {
            if (input == null) {
                throw new IllegalArgumentException("Fixture not found: " + resourcePath);
            }
            return new String(input.readAllBytes(), StandardCharsets.UTF_8);
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to read fixture: " + resourcePath, exception);
        }
    }
}
