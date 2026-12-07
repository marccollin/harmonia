package dev.harmonia.quarkus.deployment;

import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HarmoniaProcessorTest {
    @Test
    void producesExactResourceMetadataFromTheGeneratedRegistryProvider() {
        HarmoniaTemplateResourcesBuildItem resources = new HarmoniaProcessor()
                .generatedTemplateResources(getClass().getClassLoader());

        assertEquals(List.of("views/quarkus-native.html"), resources.resources());
    }

    @Test
    void registersGeneratedResourcesForNativeImageAndHotReload() {
        HarmoniaProcessor processor = new HarmoniaProcessor();
        HarmoniaTemplateResourcesBuildItem resources = processor.generatedTemplateResources(getClass().getClassLoader());
        List<NativeImageResourceBuildItem> nativeResources = new ArrayList<>();
        List<HotDeploymentWatchedFileBuildItem> watchedFiles = new ArrayList<>();

        processor.registerRegistryResources(resources, nativeResources::add, watchedFiles::add);

        assertEquals(List.of("views/quarkus-native.html"), nativeResources.get(0).getResources());
        assertEquals("views/quarkus-native.html", watchedFiles.get(0).getLocation());
    }

    @Test
    void resolvesProvidersFromTheGeneratedServiceDescriptorPath() {
        HarmoniaTemplateResourcesBuildItem resources = new HarmoniaProcessor().generatedTemplateResources(
                List.of(GeneratedRegistryProvider.class.getName()), getClass().getClassLoader());

        assertEquals(List.of("views/quarkus-native.html"), resources.resources());
    }

    @Test
    void exposesTheProcessorToQuarkusAugmentation() throws Exception {
        try (var input = Objects.requireNonNull(getClass().getClassLoader().getResourceAsStream(
                "META-INF/quarkus-build-steps.list"))) {
            assertEquals("dev.harmonia.quarkus.deployment.HarmoniaProcessor\n", new String(input.readAllBytes()));
        }
    }
}
