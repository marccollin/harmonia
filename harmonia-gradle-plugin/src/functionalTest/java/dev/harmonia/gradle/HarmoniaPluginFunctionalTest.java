package dev.harmonia.gradle;

import static org.junit.jupiter.api.Assertions.assertTrue;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import java.util.zip.ZipFile;
import org.gradle.testkit.runner.GradleRunner;
import org.junit.jupiter.api.Test;

class HarmoniaPluginFunctionalTest {
    @Test
    void validatesValidAndInvalidFixtureBuilds() throws IOException {
        Path project = Path.of("build", "functional-test", "valid-multiproject").toAbsolutePath();
        copy(Path.of("src", "functionalTest", "resources", "valid-multiproject"), project);
        var valid = GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath()
                .withArguments(":app:jar", "--stacktrace").build();
        assertTrue(valid.getOutput().contains("BUILD SUCCESSFUL"));
        String source = Files.readString(project.resolve(
                "app/build/generated/sources/harmoniaRegistry/java/dev/harmonia/generated/HarmoniaExampleAppApplicationRegistry.java"));
        assertTrue(source.contains("HarmoniaExampleLibraryApplicationRegistry"));
        try (ZipFile jar = new ZipFile(project.resolve("app/build/libs/app.jar").toFile())) {
            assertTrue(jar.getEntry("META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider") != null);
            assertTrue(jar.getEntry("META-INF/native-image/dev.harmonia/ExampleApp/resource-config.json") != null);
        }
        String nativeMetadata = Files.readString(project.resolve(
                "app/build/generated/resources/harmoniaRegistry/META-INF/native-image/dev.harmonia/"
                        + "ExampleApp/resource-config.json"));
        assertTrue(nativeMetadata.contains("\\\\Qtemplates/page.html\\\\E"));
        Path relocated = Path.of("build", "functional-test", "valid-multiproject-relocated").toAbsolutePath();
        copy(Path.of("src", "functionalTest", "resources", "valid-multiproject"), relocated);
        GradleRunner.create().withProjectDir(relocated.toFile()).withPluginClasspath()
                .withArguments(":app:generateHarmoniaRegistrySources", "--build-cache").build();
        assertTrue(source.equals(Files.readString(relocated.resolve(
                "app/build/generated/sources/harmoniaRegistry/java/dev/harmonia/generated/HarmoniaExampleAppApplicationRegistry.java"))));

        Path invalid = Path.of("build", "functional-test", "invalid-contracts").toAbsolutePath();
        copy(Path.of("src", "functionalTest", "resources", "invalid-contracts"), invalid);
        var failure = GradleRunner.create().withProjectDir(invalid.toFile()).withPluginClasspath()
                .withArguments("harmoniaValidateTemplates").buildAndFail();
        assertTrue(failure.getOutput().contains("UNKNOWN_PARAMETER"));
        assertTrue(failure.getOutput().contains("MISSING_PARAMETER"));
        assertTrue(failure.getOutput().contains("UNKNOWN_SLOT"));

        for (var fixture : Map.of(
                "self-closing", "TEMPLATE_SYNTAX",
                "unknown-component", "UNKNOWN_COMPONENT",
                "malformed-fill", "TEMPLATE_SYNTAX",
                "direct-cycle", "COMPONENT_CYCLE",
                "duplicate-components", "HARMONIA_COMPONENT").entrySet()) {
            Path structural = Path.of("build", "functional-test", fixture.getKey()).toAbsolutePath();
            copy(Path.of("src", "functionalTest", "resources", "invalid-structure", fixture.getKey()), structural);
            var structureFailure = GradleRunner.create().withProjectDir(structural.toFile()).withPluginClasspath()
                    .withArguments("harmoniaValidateTemplates").buildAndFail();
            assertTrue(structureFailure.getOutput().contains(fixture.getValue()));
        }
    }

    @Test
    void encodes_optional_parameter_without_literal_default_as_null() throws IOException {
        Path project = Path.of("build", "functional-test", "optional-parameter").toAbsolutePath();
        copy(Path.of("src", "functionalTest", "resources", "valid-multiproject"), project);
        Path card = project.resolve("library/src/main/java/example/Card.java");
        Files.writeString(card, """
                package example;

                @dev.harmonia.api.Component(name = "card", template = "components/card.html")
                public record Card(@dev.harmonia.api.Parameter(name = "title", required = false) String title) {
                }
                """);

        GradleRunner.create().withProjectDir(project.toFile()).withPluginClasspath()
                .withArguments(":library:generateHarmoniaRegistrySources").build();

        String source = Files.readString(project.resolve(
                "library/build/generated/sources/harmoniaRegistry/java/dev/harmonia/generated/HarmoniaExampleLibraryModuleRegistry.java"));
        assertTrue(source.contains("ParameterContract.DefaultKind.NULL"));
    }

    private static void copy(Path source, Path target) throws IOException {
        try (var paths = Files.walk(source)) {
            for (Path path : paths.toList()) {
                Path destination = target.resolve(source.relativize(path));
                if (Files.isDirectory(path)) Files.createDirectories(destination);
                else {
                    Files.createDirectories(destination.getParent());
                    Files.copy(path, destination, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
                }
            }
        }
    }
}
