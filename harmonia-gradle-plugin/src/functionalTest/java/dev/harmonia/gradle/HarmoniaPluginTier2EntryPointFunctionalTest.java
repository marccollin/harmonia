package dev.harmonia.gradle;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;

final class HarmoniaPluginTier2EntryPointFunctionalTest {
    @Test
    void validates_typed_full_views_and_untyped_fallback() throws IOException {
        Path valid = fixture("valid");
        var success = runner(valid).build();
        assertTrue(success.getOutput().contains("Tier 2 coverage: valid=1, invalid=0, dynamic=0"));

        Path invalidMember = fixture("invalid-member");
        replace(invalidMember.resolve("src/main/resources/views/store.html"), "product.name", "product.missing");
        var memberFailure = runner(invalidMember).buildAndFail();
        assertTrue(memberFailure.getOutput().contains("UNKNOWN_MEMBER"));
        assertTrue(memberFailure.getOutput().contains("subject=missing"));

        Path invalidRoot = fixture("invalid-root");
        replace(invalidRoot.resolve("src/main/resources/views/store.html"), "product.name", "missing.name");
        var rootFailure = runner(invalidRoot).buildAndFail();
        assertTrue(rootFailure.getOutput().contains("UNKNOWN_VARIABLE"));
        assertTrue(rootFailure.getOutput().contains("subject=missing"));

        Path untyped = fixture("untyped");
        replace(
                untyped.resolve("src/main/java/example/StoreView.java"),
                "@dev.harmonia.api.TemplateEntryPoint(template = \"views/store.html\")",
                "");
        var fallback = runner(untyped).build();
        assertTrue(fallback.getOutput().contains("Tier 2 coverage: valid=0, invalid=0, dynamic=1"));
    }

    @Test
    void rejects_duplicate_entry_point_ownership() throws IOException {
        Path duplicate = fixture("duplicate");
        Files.writeString(
                duplicate.resolve("src/main/java/example/SecondView.java"),
                """
                package example;

                @dev.harmonia.api.TemplateEntryPoint(template = "views/store.html")
                public record SecondView(Product product) {
                }
                """);

        var failure = runner(duplicate).buildAndFail();

        assertTrue(failure.getOutput().contains("HARMONIA_ENTRY_POINT"));
        assertTrue(failure.getOutput().contains("duplicate template ownership"));
    }

    private static GradleRunner runner(Path project) {
        return GradleRunner.create()
                .withProjectDir(project.toFile())
                .withPluginClasspath()
                .withArguments("generateHarmoniaRegistrySources");
    }

    private static Path fixture(String name) throws IOException {
        Path source = Path.of("src", "functionalTest", "resources", "tier2-entrypoint");
        Path target = Path.of("build", "functional-test", "tier2-entrypoint-" + name).toAbsolutePath();
        if (Files.exists(target)) {
            try (var paths = Files.walk(target)) {
                for (Path path : paths.sorted(java.util.Comparator.reverseOrder()).toList()) {
                    Files.delete(path);
                }
            }
        }
        try (var paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path destination = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) {
                    Files.createDirectories(destination);
                } else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination);
                }
            }
        }
        return target;
    }

    private static void replace(Path path, String oldValue, String newValue) throws IOException {
        Files.writeString(path, Files.readString(path).replace(oldValue, newValue));
    }
}
