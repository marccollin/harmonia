package dev.harmonia.gradle.registry;

import dev.harmonia.buildtools.RegistryDiscovery;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.workers.WorkAction;
import org.gradle.workers.WorkParameters;

/** Runs discovery in Gradle classloader isolation so project classes can be loaded reflectively. */
public abstract class RegistryDiscoveryWorkAction implements WorkAction<RegistryDiscoveryWorkAction.Parameters> {
    public interface Parameters extends WorkParameters {
        RegularFileProperty getOutputFile();

        Property<String> getDeclarationRegistryClass();
    }

    @Override
    public void execute() {
        RegistryDiscovery.discover(
                getParameters().getDeclarationRegistryClass().get(),
                getParameters().getOutputFile().get().getAsFile().toPath());
    }
}
