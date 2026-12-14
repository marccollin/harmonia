package dev.harmonia.gradle;

import dev.harmonia.api.Component;
import dev.harmonia.core.registry.ComponentRegistries;
import dev.harmonia.processor.HarmoniaProcessor;
import dev.harmonia.gradle.registry.GenerateHarmoniaRegistrySources;
import java.io.File;
import org.gradle.api.Plugin;
import org.gradle.api.Project;
import org.gradle.api.file.SourceDirectorySet;
import org.gradle.api.plugins.JavaPluginExtension;
import org.gradle.api.tasks.compile.JavaCompile;
import org.gradle.api.tasks.SourceSet;
import org.gradle.api.tasks.SourceSetContainer;

/** Configures the build-only template validation and two-stage registry compilation pipeline. */
public final class HarmoniaPlugin implements Plugin<Project> {
    private static final String GENERATOR_VERSION = "2";

    @Override
    public void apply(Project project) {
        HarmoniaExtension extension = project.getExtensions().create("harmonia", HarmoniaExtension.class);
        extension.getModuleId().convention(project.provider(() -> project.getGroup() + ":" + project.getName()));
        project.getPluginManager().withPlugin("java", ignored -> configure(project, extension));
    }

    private static void configure(Project project, HarmoniaExtension extension) {
        SourceSetContainer sourceSets = project.getExtensions().getByType(SourceSetContainer.class);
        SourceSet main = sourceSets.getByName(SourceSet.MAIN_SOURCE_SET_NAME);
        JavaPluginExtension java = project.getExtensions().getByType(JavaPluginExtension.class);
        File processor = new File(HarmoniaProcessor.class.getProtectionDomain().getCodeSource().getLocation().getPath());
        File api = new File(Component.class.getProtectionDomain().getCodeSource().getLocation().getPath());
        File core = new File(ComponentRegistries.class.getProtectionDomain().getCodeSource().getLocation().getPath());
        project.getDependencies().add("compileOnly", project.files(api));
        project.getDependencies().add("compileOnly", project.files(core));
        project.getDependencies().add("annotationProcessor", project.files(processor, api));
        project.getTasks().named(main.getCompileJavaTaskName(), JavaCompile.class, compile -> {
            compile.getOptions().getCompilerArgs().add("-processor");
            compile.getOptions().getCompilerArgs().add(HarmoniaProcessor.class.getName());
            compile.getOptions().getCompilerArgs().add("-Xlint:-processing");
            compile.getOptions().getCompilerArgs().add("-Aharmonia.moduleId=" + extension.getModuleId().get());
            compile.getOptions().getCompilerArgs().add("-Aharmonia.declarationRegistryName=" + declarationRegistryName(project));
        });
        var compileJava = project.getTasks().named(main.getCompileJavaTaskName(), JavaCompile.class);
        var generated = project.getTasks().register(
                "generateHarmoniaRegistrySources", GenerateHarmoniaRegistrySources.class, task -> {
                    task.setGroup("build");
                    task.setDescription("Validates Harmonia templates and generates deterministic registries.");
                    task.getModuleId().set(extension.getModuleId());
                    task.getRegistryMajor().set(extension.getRegistryMajor());
                    task.getRegistryMinor().set(extension.getRegistryMinor());
                    task.getTemplateRootNames().set(extension.getTemplateRoots());
                    task.getMaxDynamicPercent().set(extension.getMaxDynamicPercent());
                    task.getGeneratorVersion().set(GENERATOR_VERSION);
                    task.getDeclarationRegistryClass().set(
                            "dev.harmonia.generated." + declarationRegistryName(project));
                    task.getTemplateRoots().from(extension.getTemplateRoots().map(roots ->
                            roots.stream().map(project::file).toList()));
                    task.getDiscoveryClasspath().from(
                            compileJava.flatMap(JavaCompile::getDestinationDirectory),
                            project.getConfigurations().getByName("compileClasspath"),
                            project.getConfigurations().getByName("runtimeClasspath"));
                    task.getSourceDirectory().set(project.getLayout().getBuildDirectory().dir("generated/sources/harmoniaRegistry/java"));
                    task.getServiceDirectory().set(project.getLayout().getBuildDirectory().dir("generated/resources/harmoniaRegistry"));
                    task.dependsOn(compileJava);
                    task.dependsOn(project.getConfigurations().getByName("runtimeClasspath"));
                });
        var compileGenerated = project.getTasks().register(
                "compileHarmoniaRegistryJava", JavaCompile.class, task -> {
                    task.setGroup("build");
                    task.setDescription("Compiles generated Harmonia registries separately from application sources.");
                    task.dependsOn(generated);
                    task.setSource(generated.flatMap(GenerateHarmoniaRegistrySources::getSourceDirectory));
                    task.setClasspath(project.files(
                            compileJava.flatMap(JavaCompile::getDestinationDirectory),
                            project.getConfigurations().getByName("compileClasspath")));
                    task.getDestinationDirectory().set(project.getLayout().getBuildDirectory().dir("classes/java/harmoniaRegistry"));
                    task.getOptions().getRelease().set(java.getToolchain().getLanguageVersion().map(version -> version.asInt()));
                    task.getOptions().setEncoding("UTF-8");
                });
        main.getOutput().dir(compileGenerated.flatMap(JavaCompile::getDestinationDirectory));
        main.getOutput().dir(generated.flatMap(GenerateHarmoniaRegistrySources::getServiceDirectory));
        project.getTasks().named(main.getClassesTaskName()).configure(task -> task.dependsOn(compileGenerated));
        project.getTasks().register("harmoniaValidateTemplates", task -> {
            task.setGroup("verification");
            task.setDescription("Runs deterministic Tier 1 and Tier 2 Harmonia template validation.");
            task.dependsOn(generated);
        });
    }

    private static String declarationRegistryName(Project project) {
        StringBuilder result = new StringBuilder("HarmoniaComponentDeclarationRegistry");
        for (String part : project.getPath().replaceAll("[^A-Za-z0-9]+", " ").trim().split(" +")) {
            if (!part.isEmpty()) {
                result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return result.toString();
    }
}
