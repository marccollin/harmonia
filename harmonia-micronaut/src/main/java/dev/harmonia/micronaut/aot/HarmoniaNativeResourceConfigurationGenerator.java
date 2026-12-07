package dev.harmonia.micronaut.aot;

import dev.harmonia.api.registry.ComponentRegistryProvider;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ServiceLoader;

/** Generates GraalVM resource configuration from application-generated registry providers. */
public final class HarmoniaNativeResourceConfigurationGenerator {
    private HarmoniaNativeResourceConfigurationGenerator() {}

    public static void main(String[] arguments) throws IOException {
        if (arguments.length != 1) throw new IllegalArgumentException("Expected native resource configuration output path");
        Path output = Path.of(arguments[0]);
        var providers = ServiceLoader.load(ComponentRegistryProvider.class)
                .stream()
                .map(ServiceLoader.Provider::get)
                .toList();
        Files.createDirectories(output.getParent());
        Files.writeString(output, HarmoniaNativeMetadata.resourceConfiguration(providers));
    }
}
