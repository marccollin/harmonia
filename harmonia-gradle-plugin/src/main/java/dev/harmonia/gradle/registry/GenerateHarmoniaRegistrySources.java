package dev.harmonia.gradle.registry;

import dev.harmonia.buildtools.RegistryGenerator;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import org.gradle.api.DefaultTask;
import org.gradle.api.GradleException;
import org.gradle.api.file.ConfigurableFileCollection;
import org.gradle.api.file.DirectoryProperty;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;
import org.gradle.api.tasks.CacheableTask;
import org.gradle.api.tasks.Classpath;
import org.gradle.api.tasks.Input;
import org.gradle.api.tasks.InputFiles;
import org.gradle.api.tasks.OutputDirectory;
import org.gradle.api.tasks.PathSensitive;
import org.gradle.api.tasks.PathSensitivity;
import org.gradle.api.tasks.TaskAction;
import org.gradle.workers.WorkerExecutor;
import javax.inject.Inject;

@CacheableTask
public abstract class GenerateHarmoniaRegistrySources extends DefaultTask {
    private final WorkerExecutor workers;

    @Inject
    public GenerateHarmoniaRegistrySources(WorkerExecutor workers) {
        this.workers = workers;
    }

    @InputFiles
    @PathSensitive(PathSensitivity.RELATIVE)
    public abstract ConfigurableFileCollection getTemplateRoots();

    @Classpath
    public abstract ConfigurableFileCollection getDiscoveryClasspath();

    @Input
    public abstract Property<String> getModuleId();

    @Input
    public abstract Property<Integer> getRegistryMajor();

    @Input
    public abstract Property<Integer> getRegistryMinor();

    @Input
    public abstract ListProperty<String> getTemplateRootNames();

    @Input
    public abstract Property<Integer> getMaxDynamicPercent();

    @Input
    public abstract Property<String> getGeneratorVersion();

    @Input
    public abstract Property<String> getDeclarationRegistryClass();

    @OutputDirectory
    public abstract DirectoryProperty getSourceDirectory();

    @OutputDirectory
    public abstract DirectoryProperty getServiceDirectory();

    @TaskAction
    public void generate() throws IOException {
        Path temporary = getTemporaryDir().toPath().resolve("registry-discovery.bin");
        Files.createDirectories(temporary.getParent());
        workers.classLoaderIsolation(specification -> specification.getClasspath().from(getDiscoveryClasspath()))
                .submit(RegistryDiscoveryWorkAction.class, parameters ->
                        {
                            parameters.getOutputFile().set(temporary.toFile());
                            parameters.getDeclarationRegistryClass().set(getDeclarationRegistryClass());
                        });
        workers.await();
        try {
            new RegistryGenerator(
                    new RegistryGenerator.Request(
                            getModuleId().get(),
                            getRegistryMajor().get(),
                            getRegistryMinor().get(),
                            getTemplateRoots().getFiles().stream().map(File::toPath).toList(),
                            temporary,
                            getSourceDirectory().get().getAsFile().toPath(),
                            getServiceDirectory().get().getAsFile().toPath(),
                            getMaxDynamicPercent().get(),
                            getDiscoveryClasspath().getFiles().stream().map(File::toPath).toList()),
                    message -> getLogger().lifecycle(message)).generate();
        } catch (RegistryGenerator.GenerationException exception) {
            throw new GradleException(exception.getMessage(), exception.getCause());
        }
    }
}
