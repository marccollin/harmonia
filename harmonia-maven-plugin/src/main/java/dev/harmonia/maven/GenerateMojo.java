package dev.harmonia.maven;

import dev.harmonia.api.Component;
import dev.harmonia.buildtools.RegistryDiscovery;
import dev.harmonia.buildtools.RegistryGenerator;
import dev.harmonia.core.registry.ComponentRegistries;
import java.io.File;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.lang.reflect.InvocationTargetException;
import java.net.MalformedURLException;
import java.net.URISyntaxException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import javax.tools.Diagnostic;
import javax.tools.DiagnosticCollector;
import javax.tools.JavaCompiler;
import javax.tools.JavaFileObject;
import javax.tools.StandardJavaFileManager;
import javax.tools.ToolProvider;
import org.apache.maven.plugin.AbstractMojo;
import org.apache.maven.plugin.MojoExecutionException;
import org.apache.maven.plugin.MojoFailureException;
import org.apache.maven.plugins.annotations.LifecyclePhase;
import org.apache.maven.plugins.annotations.Mojo;
import org.apache.maven.plugins.annotations.Parameter;
import org.apache.maven.plugins.annotations.ResolutionScope;
import org.apache.maven.project.MavenProject;

/**
 * Validates Harmonia templates and generates the module and application registries. Runs after
 * {@code maven-compiler-plugin} (which must run the {@code harmonia-processor} annotation processor)
 * and compiles the generated registries into {@code target/classes}.
 */
@Mojo(
        name = "generate",
        defaultPhase = LifecyclePhase.PROCESS_CLASSES,
        requiresDependencyResolution = ResolutionScope.COMPILE_PLUS_RUNTIME,
        threadSafe = true)
public class GenerateMojo extends AbstractMojo {
    private static final String PROVIDER_SERVICE = "META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider";

    @Parameter(defaultValue = "${project}", readonly = true, required = true)
    private MavenProject project;

    /** Stable module ID. Must equal the {@code harmonia.moduleId} compiler option given to the processor. */
    @Parameter(property = "harmonia.moduleId", defaultValue = "${project.groupId}:${project.artifactId}")
    private String moduleId;

    /**
     * Simple name of the processor's declaration registry. Defaults to the name the processor derives from
     * {@code harmonia.moduleId}.
     */
    @Parameter(property = "harmonia.declarationRegistryName")
    private String declarationRegistryName;

    @Parameter(property = "harmonia.registryMajor", defaultValue = "1")
    private int registryMajor;

    @Parameter(property = "harmonia.registryMinor", defaultValue = "1")
    private int registryMinor;

    /** Template roots, relative to the project directory. Defaults to {@code src/main/resources}. */
    @Parameter
    private List<String> templateRoots;

    @Parameter(defaultValue = "${project.build.outputDirectory}", readonly = true, required = true)
    private File outputDirectory;

    @Parameter(defaultValue = "${project.build.directory}/generated-sources/harmoniaRegistry/java")
    private File generatedSourcesDirectory;

    @Parameter(defaultValue = "${project.build.directory}/generated-resources/harmoniaRegistry")
    private File generatedResourcesDirectory;

    @Parameter(property = "maven.compiler.release", defaultValue = "17")
    private int release;

    /** Maximum percentage (0-100) of expressions that may stay unverified; 100 disables the check. */
    @Parameter(property = "harmonia.maxDynamicPercent", defaultValue = "100")
    private int maxDynamicPercent;

    @Parameter(property = "harmonia.skip", defaultValue = "false")
    private boolean skip;

    @Override
    public void execute() throws MojoExecutionException, MojoFailureException {
        if (skip) {
            getLog().info("Harmonia registry generation skipped");
            return;
        }
        try {
            Path classes = outputDirectory.toPath();
            Path sources = generatedSourcesDirectory.toPath();
            Path resources = generatedResourcesDirectory.toPath();
            Files.createDirectories(classes);
            delete(sources);
            delete(resources);
            // A provider left by a previous run would be discovered as a dependency registry.
            Files.deleteIfExists(classes.resolve(PROVIDER_SERVICE));
            deleteCompiledRenderers(classes);
            Files.createDirectories(sources);
            Files.createDirectories(resources);

            String registryName = declarationRegistryName == null || declarationRegistryName.isBlank()
                    ? RegistryGenerator.declarationRegistryName(moduleId)
                    : declarationRegistryName;
            Path snapshot = Files.createTempFile("harmonia-discovery", ".bin");
            try {
                discover(RegistryGenerator.GENERATED_PACKAGE + "." + registryName, snapshot);
                generate(snapshot, sources, resources);
            } finally {
                Files.deleteIfExists(snapshot);
            }
            compile(sources, classes);
            copy(resources, classes);
        } catch (RegistryGenerator.GenerationException exception) {
            throw new MojoFailureException(exception.getMessage(), exception);
        } catch (IOException | UncheckedIOException exception) {
            throw new MojoExecutionException("Harmonia registry generation failed: " + exception.getMessage(), exception);
        }
    }

    private void generate(Path snapshot, Path sources, Path resources) throws IOException, MojoExecutionException {
        List<String> roots = templateRoots == null || templateRoots.isEmpty()
                ? List.of("src/main/resources") : templateRoots;
        Path base = project.getBasedir().toPath();
        new RegistryGenerator(
                new RegistryGenerator.Request(
                        moduleId,
                        registryMajor,
                        registryMinor,
                        roots.stream().map(root -> base.resolve(root).normalize()).toList(),
                        snapshot,
                        sources,
                        resources,
                        maxDynamicPercent,
                        projectClasspath().stream().map(Path::of).toList()),
                getLog()::info).generate();
    }

    private void discover(String declarationRegistryClass, Path snapshot) throws MojoExecutionException {
        List<URL> urls = new ArrayList<>();
        urls.add(location(RegistryDiscovery.class));
        urls.add(location(Component.class));
        for (String element : projectClasspath()) {
            urls.add(url(element));
        }
        Thread thread = Thread.currentThread();
        ClassLoader previous = thread.getContextClassLoader();
        try (URLClassLoader loader = new URLClassLoader(urls.toArray(URL[]::new), ClassLoader.getPlatformClassLoader())) {
            // ServiceLoader resolves dependency registries through the context class loader.
            thread.setContextClassLoader(loader);
            loader.loadClass(RegistryDiscovery.class.getName())
                    .getMethod("discover", String.class, Path.class)
                    .invoke(null, declarationRegistryClass, snapshot);
        } catch (InvocationTargetException exception) {
            throw new MojoExecutionException("Harmonia registry discovery failed", exception.getCause());
        } catch (ReflectiveOperationException | IOException exception) {
            throw new MojoExecutionException("Harmonia registry discovery failed", exception);
        } finally {
            thread.setContextClassLoader(previous);
        }
    }

    private void compile(Path sources, Path classes) throws IOException, MojoExecutionException, MojoFailureException {
        List<Path> files;
        try (Stream<Path> walk = Files.walk(sources)) {
            files = walk.filter(path -> path.toString().endsWith(".java")).sorted().toList();
        }
        if (files.isEmpty()) {
            return;
        }
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            throw new MojoExecutionException("Harmonia requires a JDK (not a JRE) to compile generated registries");
        }
        Set<String> classpath = new LinkedHashSet<>(projectClasspath());
        classpath.add(path(location(Component.class)));
        classpath.add(path(location(ComponentRegistries.class)));
        DiagnosticCollector<JavaFileObject> diagnostics = new DiagnosticCollector<>();
        boolean success;
        try (StandardJavaFileManager manager = compiler.getStandardFileManager(diagnostics, null, StandardCharsets.UTF_8)) {
            List<String> options = List.of(
                    "-d", classes.toString(),
                    "-classpath", String.join(File.pathSeparator, classpath),
                    "--release", Integer.toString(release),
                    "-encoding", "UTF-8",
                    "-proc:none");
            success = compiler.getTask(null, manager, diagnostics, options, null,
                    manager.getJavaFileObjectsFromPaths(files)).call();
        }
        if (!success) {
            throw new MojoFailureException("Compilation of generated Harmonia registries failed:" + System.lineSeparator()
                    + diagnostics.getDiagnostics().stream()
                            .filter(diagnostic -> diagnostic.getKind() == Diagnostic.Kind.ERROR)
                            .map(diagnostic -> diagnostic.toString())
                            .collect(Collectors.joining(System.lineSeparator())));
        }
    }

    private Set<String> projectClasspath() throws MojoExecutionException {
        try {
            Set<String> result = new LinkedHashSet<>(project.getCompileClasspathElements());
            result.addAll(project.getRuntimeClasspathElements());
            return result;
        } catch (org.apache.maven.artifact.DependencyResolutionRequiredException exception) {
            throw new MojoExecutionException("Unable to resolve the project classpath", exception);
        }
    }

    private static void copy(Path from, Path to) throws IOException {
        try (Stream<Path> walk = Files.walk(from)) {
            for (Path source : walk.filter(Files::isRegularFile).sorted().toList()) {
                Path target = to.resolve(from.relativize(source).toString());
                Files.createDirectories(target.getParent());
                Files.copy(source, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
            }
        }
    }

    /** Renderer classes of removed or renamed templates would otherwise linger in the output directory. */
    private static void deleteCompiledRenderers(Path classes) throws IOException {
        Path generated = classes.resolve(RegistryGenerator.GENERATED_PACKAGE.replace('.', '/'));
        if (!Files.isDirectory(generated)) {
            return;
        }
        try (Stream<Path> files = Files.list(generated)) {
            for (Path file : files.filter(path -> path.getFileName().toString()
                    .matches("Harmonia.*Compiled\\d+(\\$.*)?\\.class")).toList()) {
                Files.delete(file);
            }
        }
    }

    private static void delete(Path directory) throws IOException {
        if (!Files.exists(directory)) {
            return;
        }
        try (Stream<Path> walk = Files.walk(directory)) {
            for (Path path : walk.sorted(Comparator.reverseOrder()).toList()) {
                Files.delete(path);
            }
        }
    }

    private static URL location(Class<?> type) {
        return type.getProtectionDomain().getCodeSource().getLocation();
    }

    private static String path(URL url) {
        try {
            return Path.of(url.toURI()).toString();
        } catch (URISyntaxException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private static URL url(String element) throws MojoExecutionException {
        try {
            return new File(element).toURI().toURL();
        } catch (MalformedURLException exception) {
            throw new MojoExecutionException("Invalid classpath element " + element, exception);
        }
    }
}
