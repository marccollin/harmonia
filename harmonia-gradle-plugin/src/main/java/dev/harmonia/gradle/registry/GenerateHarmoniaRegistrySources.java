package dev.harmonia.gradle.registry;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.parser.html.TemplateParseException;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.validation.ComponentCycleDetector;
import dev.harmonia.core.validation.TemplateValidator;
import dev.harmonia.core.validation.TemplateTypeValidator;
import dev.harmonia.core.validation.TemplateValidationResult;
import dev.harmonia.gradle.diagnostic.GradleDiagnosticReporter;
import dev.harmonia.gradle.discovery.TemplateDiscovery;
import java.io.DataInputStream;
import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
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
        Snapshot snapshot = read(temporary);
        RegistryVersion version = new RegistryVersion(getRegistryMajor().get(), getRegistryMinor().get());
        for (RegistryDiscoveryWorkAction.Registry dependency : snapshot.dependencies()) {
            if (dependency.major() != version.major()) {
                throw new GradleException("REGISTRY_INCOMPATIBLE: registry " + dependency.moduleId()
                        + " uses incompatible version " + dependency.major() + "." + dependency.minor());
            }
        }
        List<SourceResource> sources = new TemplateDiscovery().discover(getTemplateRoots().getFiles().stream()
                .map(File::toPath).toList());
        List<dev.harmonia.core.ast.template.Template> templates;
        try {
            HtmlTemplateParser parser = new HtmlTemplateParser();
            templates = sources.stream().map(parser::parse).toList();
        } catch (TemplateParseException exception) {
            throw new GradleException(exception.code() + ": " + exception.getMessage(), exception);
        } catch (RuntimeException exception) {
            throw new GradleException(exception.getMessage(), exception);
        }
        Map<String, dev.harmonia.core.ast.template.Template> templatesByPath = templates.stream()
                .collect(Collectors.toMap(value -> value.resource().logicalPath(), value -> value));
        for (TemplateEntryPointContract entryPoint : snapshot.entryPoints()) {
            if (!templatesByPath.containsKey(entryPoint.templatePath())) {
                throw new GradleException(
                        "ENTRY_POINT_INVALID: missing template " + entryPoint.templatePath()
                                + " for " + entryPoint.modelType());
            }
        }
        TemplateValidator validator = new TemplateValidator();
        List<ComponentContract> current = snapshot.declarations().stream()
                .map(declaration -> contract(declaration, templatesByPath.get(declaration.templatePath()), validator))
                .sorted(Comparator.comparing(ComponentContract::name))
                .toList();
        List<ComponentContract> dependencies = snapshot.dependencies().stream()
                .flatMap(registry -> registry.components().stream())
                .toList();
        List<ComponentContract> all = new ArrayList<>(current);
        all.addAll(dependencies);
        List<ValidationDiagnostic> diagnostics = new ArrayList<>(validator.validate(templates, all));
        diagnostics.addAll(new ComponentCycleDetector().detect(templates, all));
        if (!diagnostics.isEmpty()) {
            GradleDiagnosticReporter reporter = new GradleDiagnosticReporter();
            throw new GradleException(diagnostics.stream().map(reporter::format).collect(Collectors.joining(System.lineSeparator())));
        }
        List<StaticTypeContract> staticTypes = mergedStaticTypes(snapshot);
        List<TemplateEntryPointContract> entryPoints = mergedEntryPoints(snapshot);
        TemplateValidationResult tier2 = new TemplateTypeValidator(
                        StaticTypeRegistry.of(staticTypes), all, entryPoints)
                .validate(templates);
        getLogger().lifecycle(tier2.coverage().summary());
        if (!tier2.diagnostics().isEmpty()) {
            GradleDiagnosticReporter reporter = new GradleDiagnosticReporter();
            throw new GradleException(
                    tier2.diagnostics().stream()
                                    .map(reporter::format)
                                    .collect(Collectors.joining(System.lineSeparator()))
                            + System.lineSeparator()
                            + tier2.coverage().summary());
        }
        String stem = registryStem(getModuleId().get());
        String packageName = "dev.harmonia.generated";
        String moduleClass = packageName + ".Harmonia" + stem + "ModuleRegistry";
        String applicationClass = packageName + ".Harmonia" + stem + "ApplicationRegistry";
        String providerClass = packageName + ".Harmonia" + stem + "ModuleRegistryProvider";
        List<String> resources = sources.stream().map(SourceResource::logicalPath).toList();
        String accessors = snapshot.accessorRegistry().isBlank()
                ? "type -> java.util.Optional.empty()"
                : "new " + snapshot.accessorRegistry() + "()";
        RegistrySourceGenerator generator = new RegistrySourceGenerator();
        writeJava(moduleClass, generator.moduleSource(
                getModuleId().get(),
                moduleClass,
                current,
                resources,
                accessors,
                snapshot.staticTypes(),
                snapshot.entryPoints(),
                version.major(),
                version.minor()));
        List<String> registries = new ArrayList<>();
        registries.add(moduleClass);
        registries.addAll(snapshot.dependencies().stream().map(RegistryDiscoveryWorkAction.Registry::className).toList());
        writeJava(applicationClass, generator.applicationSource(
                getModuleId().get(), applicationClass, registries, version.major(), version.minor()));
        writeJava(providerClass, generator.providerSource(providerClass, applicationClass));
        Path provider = getServiceDirectory().file(
                "META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider").get().getAsFile().toPath();
        Files.createDirectories(provider.getParent());
        Files.writeString(provider, providerClass + System.lineSeparator());
        writeNativeResourceMetadata(stem, resources);
    }

    private ComponentContract contract(
            RegistryDiscoveryWorkAction.Declaration declaration,
            dev.harmonia.core.ast.template.Template template,
            TemplateValidator validator) {
        if (template == null) {
            throw new GradleException("REGISTRY_INVALID: missing component template " + declaration.templatePath());
        }
        List<ParameterContract> parameters = declaration.parameters().stream()
                .map(parameter -> new ParameterContract(
                        parameter.name(),
                        parameter.type(),
                        parameter.required(),
                        parameter.hasDefault() ? ParameterContract.DefaultKind.LITERAL
                                : parameter.required() ? ParameterContract.DefaultKind.NONE : ParameterContract.DefaultKind.NULL,
                        parameter.hasDefault() ? java.util.Optional.of(parameter.defaultValue()) : java.util.Optional.empty(),
                        java.util.Optional.empty()))
                .toList();
        List<String> dependencies = componentDependencies(template.nodes());
        return new ComponentContract(
                declaration.name(), declaration.javaType(), declaration.templatePath(), template.resource().sha256(),
                parameters, validator.slots(template), dependencies);
    }

    private static List<String> componentDependencies(List<dev.harmonia.core.ast.template.TemplateNode> nodes) {
        List<String> result = new ArrayList<>();
        for (dev.harmonia.core.ast.template.TemplateNode node : nodes) {
            if (node instanceof dev.harmonia.core.ast.template.ElementNode element) {
                if (element.name().regionMatches(true, 0, "comp:", 0, 5)
                        && !element.name().equalsIgnoreCase("comp:slot")
                        && !element.name().equalsIgnoreCase("comp:fill")) {
                    result.add(element.name().substring(5));
                }
                result.addAll(componentDependencies(element.children()));
            }
        }
        return result.stream().distinct().sorted().toList();
    }

    private void writeJava(String className, String source) throws IOException {
        Path path = getSourceDirectory().file(className.replace('.', '/') + ".java").get().getAsFile().toPath();
        Files.createDirectories(path.getParent());
        Files.writeString(path, source);
    }

    private void writeNativeResourceMetadata(String stem, List<String> resources) throws IOException {
        Path path = getServiceDirectory().file(
                "META-INF/native-image/dev.harmonia/" + stem + "/resource-config.json")
                .get().getAsFile().toPath();
        Files.createDirectories(path.getParent());
        String includes = resources.stream()
                .map(resource -> "{\"pattern\":\"\\\\Q" + resource.replace("\\", "\\\\").replace("\"", "\\\"")
                        + "\\\\E\"}")
                .collect(Collectors.joining(","));
        Files.writeString(path, "{\"resources\":{\"includes\":[" + includes + "]}}" + System.lineSeparator());
    }

    private static String registryStem(String moduleId) {
        String result = moduleId.replaceAll("[^A-Za-z0-9]", " ");
        StringBuilder stem = new StringBuilder();
        for (String part : result.split(" +")) {
            if (!part.isEmpty()) stem.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
        }
        return stem.isEmpty() ? "Application" : stem.toString();
    }

    private static Snapshot read(Path input) throws IOException {
        try (DataInputStream data = new DataInputStream(Files.newInputStream(input))) {
            String accessorRegistry = data.readUTF();
            List<StaticTypeContract> staticTypes = readStaticTypes(data);
            List<TemplateEntryPointContract> entryPoints = readEntryPoints(data);
            List<RegistryDiscoveryWorkAction.Declaration> declarations = new ArrayList<>();
            for (int index = 0, count = data.readInt(); index < count; index++) {
                String name = data.readUTF();
                String javaType = data.readUTF();
                String template = data.readUTF();
                List<RegistryDiscoveryWorkAction.Parameter> parameters = new ArrayList<>();
                for (int parameter = 0, total = data.readInt(); parameter < total; parameter++) {
                    parameters.add(new RegistryDiscoveryWorkAction.Parameter(
                            data.readUTF(), data.readUTF(), data.readBoolean(), data.readBoolean(), data.readUTF()));
                }
                declarations.add(new RegistryDiscoveryWorkAction.Declaration(name, javaType, template, parameters));
            }
            List<RegistryDiscoveryWorkAction.Registry> registries = new ArrayList<>();
            for (int index = 0, count = data.readInt(); index < count; index++) {
                String moduleId = data.readUTF();
                String className = data.readUTF();
                int major = data.readInt();
                int minor = data.readInt();
                List<ComponentContract> components = new ArrayList<>();
                for (int component = 0, total = data.readInt(); component < total; component++) {
                    components.add(readComponent(data));
                }
                registries.add(new RegistryDiscoveryWorkAction.Registry(
                        moduleId,
                        className,
                        major,
                        minor,
                        components,
                        readStaticTypes(data),
                        readEntryPoints(data)));
            }
            return new Snapshot(accessorRegistry, declarations, staticTypes, entryPoints, registries);
        }
    }

    private static List<StaticTypeContract> readStaticTypes(DataInputStream data) throws IOException {
        List<StaticTypeContract> result = new ArrayList<>();
        for (int index = 0, count = data.readInt(); index < count; index++) {
            String signature = data.readUTF();
            List<StaticMemberContract> members = new ArrayList<>();
            for (int member = 0, total = data.readInt(); member < total; member++) {
                String name = data.readUTF();
                StaticMemberContract.Kind kind = StaticMemberContract.Kind.valueOf(data.readUTF());
                List<String> arguments = new ArrayList<>();
                for (int argument = 0, argumentCount = data.readInt(); argument < argumentCount; argument++) {
                    arguments.add(data.readUTF());
                }
                members.add(new StaticMemberContract(name, kind, arguments, data.readUTF()));
            }
            result.add(new StaticTypeContract(signature, members));
        }
        return List.copyOf(result);
    }

    private static List<TemplateEntryPointContract> readEntryPoints(DataInputStream data) throws IOException {
        List<TemplateEntryPointContract> result = new ArrayList<>();
        for (int index = 0, count = data.readInt(); index < count; index++) {
            String templatePath = data.readUTF();
            String modelType = data.readUTF();
            List<RootVariableContract> roots = new ArrayList<>();
            for (int root = 0, total = data.readInt(); root < total; root++) {
                roots.add(new RootVariableContract(data.readUTF(), data.readUTF(), data.readBoolean()));
            }
            result.add(new TemplateEntryPointContract(templatePath, modelType, roots));
        }
        return List.copyOf(result);
    }

    private static ComponentContract readComponent(DataInputStream data) throws IOException {
        String name = data.readUTF();
        String type = data.readUTF();
        String template = data.readUTF();
        String digest = data.readUTF();
        List<ParameterContract> parameters = new ArrayList<>();
        for (int index = 0, count = data.readInt(); index < count; index++) {
            String parameterName = data.readUTF();
            String signature = data.readUTF();
            boolean required = data.readBoolean();
            ParameterContract.DefaultKind kind = ParameterContract.DefaultKind.valueOf(data.readUTF());
            java.util.Optional<String> defaultValue = data.readBoolean() ? java.util.Optional.of(data.readUTF()) : java.util.Optional.empty();
            java.util.Optional<String> accessor = data.readBoolean() ? java.util.Optional.of(data.readUTF()) : java.util.Optional.empty();
            parameters.add(new ParameterContract(parameterName, signature, required, kind, defaultValue, accessor));
        }

        List<dev.harmonia.api.registry.SlotContract> slots = new ArrayList<>();
        for (int index = 0, count = data.readInt(); index < count; index++) {
            slots.add(new dev.harmonia.api.registry.SlotContract(data.readUTF(), data.readBoolean(), data.readBoolean()));
        }
        List<String> dependencies = new ArrayList<>();
        for (int index = 0, count = data.readInt(); index < count; index++) dependencies.add(data.readUTF());
        return new ComponentContract(name, type, template, digest, parameters, slots, dependencies);
    }

    private static List<StaticTypeContract> mergedStaticTypes(Snapshot snapshot) {
        Map<String, StaticTypeContract> result = new java.util.TreeMap<>();
        List<StaticTypeContract> candidates = new ArrayList<>(snapshot.staticTypes());
        snapshot.dependencies().forEach(dependency -> candidates.addAll(dependency.staticTypes()));
        for (StaticTypeContract candidate : candidates) {
            StaticTypeContract previous = result.putIfAbsent(candidate.typeSignature(), candidate);
            if (previous != null && !previous.equals(candidate)) {
                throw new GradleException(
                        "REGISTRY_INVALID: conflicting static type contract for "
                                + candidate.typeSignature());
            }
        }
        return List.copyOf(result.values());
    }

    private static List<TemplateEntryPointContract> mergedEntryPoints(Snapshot snapshot) {
        Map<String, TemplateEntryPointContract> result = new java.util.TreeMap<>();
        List<TemplateEntryPointContract> candidates = new ArrayList<>(snapshot.entryPoints());
        snapshot.dependencies().forEach(dependency -> candidates.addAll(dependency.entryPoints()));
        for (TemplateEntryPointContract candidate : candidates) {
            TemplateEntryPointContract previous =
                    result.putIfAbsent(candidate.templatePath(), candidate);
            if (previous != null) {
                throw new GradleException(
                        "ENTRY_POINT_INVALID: duplicate template entry point for "
                                + candidate.templatePath());
            }
        }
        return List.copyOf(result.values());
    }

    private record Snapshot(
            String accessorRegistry,
            List<RegistryDiscoveryWorkAction.Declaration> declarations,
            List<StaticTypeContract> staticTypes,
            List<TemplateEntryPointContract> entryPoints,
            List<RegistryDiscoveryWorkAction.Registry> dependencies) {
    }
}
