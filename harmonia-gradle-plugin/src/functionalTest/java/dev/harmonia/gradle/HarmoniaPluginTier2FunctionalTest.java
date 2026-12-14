package dev.harmonia.gradle;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;

final class HarmoniaPluginTier2FunctionalTest {
    @Test
    void validates_known_component_members_and_preserves_dynamic_views() throws IOException {
        Path valid = fixture("tier2-valid");
        var success = runner(valid, ":app:generateHarmoniaRegistrySources").build();
        assertTrue(
                success.getOutput().contains("Tier 2 coverage: valid=2, invalid=0, dynamic=0"),
                success.getOutput());
        String application = Files.readString(valid.resolve(
                "app/build/generated/sources/harmoniaRegistry/java/dev/harmonia/generated/"
                        + "HarmoniaExampleTier2AppApplicationRegistry.java"));
        assertTrue(application.contains("HarmoniaExampleTier2LibraryApplicationRegistry"));

        Path invalid = fixture("tier2-invalid-member");
        var failure = runner(invalid, ":library:generateHarmoniaRegistrySources").buildAndFail();
        assertTrue(failure.getOutput().contains("UNKNOWN_MEMBER"));
        assertTrue(failure.getOutput().contains("components/product-card.html:1:31"));
        assertTrue(failure.getOutput().contains("subject=name2"));
        assertTrue(failure.getOutput().contains("target=example.Product"));
    }

    @Test
    void validates_complete_expression_fixture_and_generates_deterministic_metadata() throws IOException {
        Path project = fixture("tier2-complete-expressions");
        var success = runner(project, "generateHarmoniaRegistrySources").build();
        assertTrue(success.getOutput().contains("Tier 2 coverage:"));
        Path source = project.resolve(
                "build/generated/sources/harmoniaRegistry/java/dev/harmonia/generated/"
                        + "HarmoniaExampleTier2CompleteModuleRegistry.java");
        String first = Files.readString(source);
        runner(project, "generateHarmoniaRegistrySources", "--rerun-tasks").build();
        assertEquals(first, Files.readString(source));
        assertTrue(first.contains("StaticTypeContract(\"example.Product\""));
        assertTrue(first.contains("StaticMemberContract.Kind.METHOD"));
        assertTrue(first.contains("RegistryVersion(1, 1)"));
    }

    @Test
    void fails_template_validation_for_malformed_expression() throws IOException {
        Path project = fixture("tier2-malformed-expression");
        var failure = runner(project, "harmoniaValidateTemplates").buildAndFail();

        assertTrue(failure.getOutput().contains("Expected property name"), failure.getOutput());
        assertTrue(failure.getOutput().contains("templates/page.html:1"), failure.getOutput());
    }

    @Test
    void fails_the_build_when_dynamic_expressions_exceed_the_threshold() throws IOException {
        Path project = fixture("tier2-dynamic-threshold");

        var allowed = runner(project, "generateHarmoniaRegistrySources", "-PmaxDynamic=100").build();
        assertTrue(allowed.getOutput().contains("dynamic=1"), allowed.getOutput());

        var failure = runner(project, "generateHarmoniaRegistrySources", "-PmaxDynamic=50").buildAndFail();
        assertTrue(failure.getOutput().contains("DYNAMIC_COVERAGE_EXCEEDED"), failure.getOutput());
        assertTrue(failure.getOutput().contains("maximum 50%"), failure.getOutput());
    }

    private static GradleRunner runner(Path project, String... arguments) {
        return GradleRunner.create()
                .withProjectDir(project.toFile())
                .withPluginClasspath()
                .withArguments(arguments);
    }

    private static Path fixture(String name) throws IOException {
        Path source = Path.of("src", "functionalTest", "resources", name);
        Path target = Path.of("build", "functional-test", name).toAbsolutePath();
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
}
