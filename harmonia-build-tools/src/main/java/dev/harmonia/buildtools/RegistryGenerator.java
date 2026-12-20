package dev.harmonia.buildtools;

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
import java.io.DataInputStream;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;
import java.util.stream.Collectors;

/**
 * Validates templates (Tier 1 and Tier 2) and writes the deterministic registry sources. Build-tool
 * neutral: Gradle and Maven plugins both delegate here.
 */
public final class RegistryGenerator {
    /** Failure carrying a user-facing, code-prefixed message. */
    public static final class GenerationException extends RuntimeException {
        private static final long serialVersionUID = 1L;

        public GenerationException(String message) {
            super(message);
        }

        public GenerationException(String message, Throwable cause) {
            super(message, cause);
        }
    }

    public record Request(
            String moduleId,
            int registryMajor,
            int registryMinor,
            List<Path> templateRoots,
            Path discoveryFile,
            Path sourceDirectory,
            Path serviceDirectory,
            int maxDynamicPercent,
            List<Path> classpath) {
        public Request {
            templateRoots = List.copyOf(templateRoots);
            classpath = List.copyOf(classpath);
            if (maxDynamicPercent < 0 || maxDynamicPercent > 100) {
                throw new IllegalArgumentException("maxDynamicPercent must be between 0 and 100");
            }
        }

        /**
         * A request without the application classpath: model classes are then not visible to the trial
         * compilation, so renderers are generated without direct property reads.
         */
        public Request(String moduleId, int registryMajor, int registryMinor, List<Path> templateRoots,
                Path discoveryFile, Path sourceDirectory, Path serviceDirectory, int maxDynamicPercent) {
            this(moduleId, registryMajor, registryMinor, templateRoots, discoveryFile, sourceDirectory,
                    serviceDirectory, maxDynamicPercent, List.of());
        }
    }

    private final Request request;
    private final Consumer<String> info;

    public RegistryGenerator(Request request, Consumer<String> info) {
        this.request = request;
        this.info = info;
    }

    /** Fully-qualified generated package shared by every Harmonia module. */
    public static final String GENERATED_PACKAGE = "dev.harmonia.generated";

    /** Simple name of the declaration registry the annotation processor emits for a module ID. */
    public static String declarationRegistryName(String moduleId) {
        StringBuilder result = new StringBuilder("HarmoniaComponentDeclarationRegistry");
        for (String part : moduleId.replaceAll("[^A-Za-z0-9]+", " ").trim().split(" +")) {
            if (!part.isEmpty()) {
                result.append(Character.toUpperCase(part.charAt(0))).append(part.substring(1));
            }
        }
        return result.toString();
    }

    public void generate() throws IOException {
        Snapshot snapshot = read(request.discoveryFile());
        RegistryVersion version = new RegistryVersion(request.registryMajor(), request.registryMinor());
        for (RegistryDiscovery.Registry dependency : snapshot.dependencies()) {
            if (dependency.major() != version.major()) {
                throw new GenerationException("REGISTRY_INCOMPATIBLE: registry " + dependency.moduleId()
                        + " uses incompatible version " + dependency.major() + "." + dependency.minor());
            }
        }
        List<SourceResource> sources = new TemplateDiscovery().discover(request.templateRoots());
        List<dev.harmonia.core.ast.template.Template> templates;
        try {
            HtmlTemplateParser parser = new HtmlTemplateParser();
            templates = sources.stream().map(parser::parse).toList();
        } catch (TemplateParseException exception) {
            throw new GenerationException(exception.code() + ": " + exception.getMessage(), exception);
        } catch (RuntimeException exception) {
            throw new GenerationException(exception.getMessage(), exception);
        }
        Map<String, dev.harmonia.core.ast.template.Template> templatesByPath = templates.stream()
                .collect(Collectors.toMap(value -> value.resource().logicalPath(), value -> value));
        for (TemplateEntryPointContract entryPoint : snapshot.entryPoints()) {
            if (!templatesByPath.containsKey(entryPoint.templatePath())) {
                throw new GenerationException(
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
            DiagnosticReporter reporter = new DiagnosticReporter();
            throw new GenerationException(diagnostics.stream().map(reporter::format).collect(Collectors.joining(System.lineSeparator())));
        }
        List<StaticTypeContract> staticTypes = mergedStaticTypes(snapshot);
        List<TemplateEntryPointContract> entryPoints = mergedEntryPoints(snapshot);
        TemplateTypeValidator typeValidator = new TemplateTypeValidator(
                StaticTypeRegistry.of(staticTypes), all, entryPoints);
        TemplateValidationResult tier2 = typeValidator.validate(templates);
        info.accept(tier2.coverage().summary());
        if (!tier2.diagnostics().isEmpty()) {
            DiagnosticReporter reporter = new DiagnosticReporter();
            throw new GenerationException(
                    tier2.diagnostics().stream()
                                    .map(reporter::format)
                                    .collect(Collectors.joining(System.lineSeparator()))
                            + System.lineSeparator()
                            + tier2.coverage().summary());
        }
        if (tier2.coverage().dynamicPercent() > request.maxDynamicPercent()) {
            throw new GenerationException(String.format(
                    "DYNAMIC_COVERAGE_EXCEEDED: %.1f%% of expressions are not statically verified (maximum %d%%). %s",
                    tier2.coverage().dynamicPercent(),
                    request.maxDynamicPercent(),
                    tier2.coverage().summary()));
        }
        String stem = registryStem(request.moduleId());
        String packageName = GENERATED_PACKAGE;
        String moduleClass = packageName + ".Harmonia" + stem + "ModuleRegistry";
        String applicationClass = packageName + ".Harmonia" + stem + "ApplicationRegistry";
        String providerClass = packageName + ".Harmonia" + stem + "ModuleRegistryProvider";
        List<String> resources = sources.stream().map(SourceResource::logicalPath).toList();
        String accessors = snapshot.accessorRegistry().isBlank()
                ? "type -> java.util.Optional.empty()"
                : "new " + snapshot.accessorRegistry() + "()";
        RegistrySourceGenerator generator = new RegistrySourceGenerator();
        List<String> compiledClasses =
                writeCompiledTemplates(stem, packageName, templates, typeValidator, snapshot.javaAccess(), current);
        writeJava(moduleClass, generator.moduleSource(
                request.moduleId(),
                moduleClass,
                current,
                resources,
                accessors,
                snapshot.staticTypes(),
                snapshot.entryPoints(),
                compiledClasses,
                version.major(),
                version.minor()));
        List<String> registries = new ArrayList<>();
        registries.add(moduleClass);
        registries.addAll(snapshot.dependencies().stream().map(RegistryDiscovery.Registry::className).toList());
        writeJava(applicationClass, generator.applicationSource(
                request.moduleId(), applicationClass, registries, version.major(), version.minor()));
        writeJava(providerClass, generator.providerSource(providerClass, applicationClass));
        Path provider = request.serviceDirectory().resolve(
                "META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider");
        Files.createDirectories(provider.getParent());
        Files.writeString(provider, providerClass + System.lineSeparator());
        writeNativeResourceMetadata(stem, resources);
    }

    private ComponentContract contract(
            RegistryDiscovery.Declaration declaration,
            dev.harmonia.core.ast.template.Template template,
            TemplateValidator validator) {
        if (template == null) {
            throw new GenerationException("REGISTRY_INVALID: missing component template " + declaration.templatePath());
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
                        && !element.name().equalsIgnoreCase("comp:block")
                        && !element.name().equalsIgnoreCase("comp:fill")) {
                    result.add(element.name().substring(5));
                }
                result.addAll(componentDependencies(element.children()));
            }
        }
        return result.stream().distinct().sorted().toList();
    }

    /**
     * Generates one renderer per template. A component's renderer gets an entry point for direct calls, and calls
     * between renderers of this build use it. The steps keep every template that compiled before compiled:
     * <ol>
     * <li>each template is generated plainly, without typed reads or direct calls; one that is too large for a
     * class is left to the interpreter, and nothing calls it directly;</li>
     * <li>each remaining template is generated with typed reads and direct calls to the remaining components;</li>
     * <li>when any of those differs from its plain version, all of them are compiled together against the
     * application classpath, and one that fails is generated plainly instead.</li>
     * </ol>
     */
    private List<String> writeCompiledTemplates(
            String stem, String packageName, List<dev.harmonia.core.ast.template.Template> templates,
            TemplateTypeValidator typeValidator, Map<String, Map<String, String>> javaAccess,
            List<ComponentContract> components)
            throws IOException {
        dev.harmonia.core.render.program.RenderProgramCompiler compiler =
                new dev.harmonia.core.render.program.RenderProgramCompiler(
                        new dev.harmonia.core.parser.expression.ExpressionParser());
        dev.harmonia.core.render.CompiledProgramGenerator generator =
                new dev.harmonia.core.render.CompiledProgramGenerator();
        List<dev.harmonia.core.ast.template.Template> ordered = templates.stream()
                .sorted(java.util.Comparator.comparing(template -> template.resource().logicalPath()))
                .toList();
        Map<String, ComponentContract> componentsByPath = new java.util.HashMap<>();
        components.forEach(contract -> componentsByPath.put(contract.templatePath(), contract));
        int size = ordered.size();
        String[] names = new String[size];
        String[] paths = new String[size];
        dev.harmonia.core.render.program.RenderProgram[] programs = new dev.harmonia.core.render.program.RenderProgram[size];
        String[] plain = new String[size];
        boolean[] kept = new boolean[size];
        Map<String, dev.harmonia.core.render.CompiledCalls.Callee> callees = new java.util.LinkedHashMap<>();
        for (int index = 0; index < size; index++) {
            names[index] = "Harmonia" + stem + "Compiled" + index;
            paths[index] = ordered.get(index).resource().logicalPath();
            programs[index] = compiler.compile(ordered.get(index));
            ComponentContract self = componentsByPath.get(paths[index]);
            plain[index] = generator.generate(programs[index], packageName, names[index],
                    dev.harmonia.core.render.CompiledTypes.none(),
                    new dev.harmonia.core.render.CompiledCalls(self, Map.of()));
            String problem = fitsInAClass(plain[index], packageName, names[index], request.classpath());
            if (problem != null) {
                info.accept("Harmonia: " + paths[index] + " is too large to compile (" + problem
                        + "); it will be interpreted at runtime");
                continue;
            }
            kept[index] = true;
            if (self != null) {
                callees.put(self.name(),
                        new dev.harmonia.core.render.CompiledCalls.Callee(self, packageName + "." + names[index]));
            }
        }
        String[] sources = new String[size];
        Map<String, String> all = new java.util.LinkedHashMap<>();
        boolean anyDifferent = false;
        for (int index = 0; index < size; index++) {
            if (!kept[index]) continue;
            dev.harmonia.core.render.CompiledTypes types = new dev.harmonia.core.render.CompiledTypes(
                    typeValidator.types(), typeValidator.rootTypes(paths[index]).orElse(Map.of()), javaAccess);
            sources[index] = generator.generate(programs[index], packageName, names[index], types,
                    new dev.harmonia.core.render.CompiledCalls(componentsByPath.get(paths[index]), callees));
            anyDifferent |= !sources[index].equals(plain[index]);
            all.put(names[index], sources[index]);
        }
        // Typed reads name the application's model classes and direct calls name other renderers: compile them
        // all together, and generate plainly any renderer that fails rather than breaking the build.
        Map<String, String> problems = anyDifferent ? trialCompile(all, request.classpath()) : Map.of();
        List<String> classes = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            if (!kept[index]) continue;
            String source = sources[index];
            String problem = problems.get(names[index]);
            if (problem != null && !source.equals(plain[index])) {
                info.accept("Harmonia: " + paths[index] + " does not compile with direct property reads or calls ("
                        + problem + "); it is generated without them");
                source = plain[index];
            }
            writeJava(packageName + "." + names[index], source);
            classes.add(packageName + "." + names[index]);
        }
        return classes;
    }

    /**
     * Compiles the given renderers, keyed by simple name, in one compiler run, and returns the first error of
     * each one that fails. Without a system compiler none can be checked, so all are reported.
     */
    static Map<String, String> trialCompile(Map<String, String> sources, List<Path> classpath) throws IOException {
        Map<String, String> problems = new java.util.LinkedHashMap<>();
        if (sources.isEmpty()) {
            return problems;
        }
        javax.tools.JavaCompiler compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            sources.keySet().forEach(name -> problems.put(name, "no Java compiler available to check them"));
            return problems;
        }
        Path directory = Files.createTempDirectory("harmonia-typed-trial");
        try {
            List<String> arguments = new ArrayList<>(List.of("-proc:none", "-classpath",
                    trialClasspath(classpath), "-d", directory.toString()));
            Map<String, String> namesByFile = new java.util.HashMap<>();
            for (Map.Entry<String, String> entry : sources.entrySet()) {
                Path file = directory.resolve(entry.getKey() + ".java");
                Files.writeString(file, entry.getValue());
                arguments.add(file.toString());
                namesByFile.put(file.toUri().getPath(), entry.getKey());
            }
            javax.tools.DiagnosticCollector<javax.tools.JavaFileObject> diagnostics =
                    new javax.tools.DiagnosticCollector<>();
            try (javax.tools.StandardJavaFileManager files = compiler.getStandardFileManager(diagnostics, null, null)) {
                List<String> options = arguments.subList(0, 5);
                Iterable<? extends javax.tools.JavaFileObject> units = files.getJavaFileObjectsFromStrings(
                        arguments.subList(5, arguments.size()));
                if (Boolean.TRUE.equals(compiler.getTask(null, files, diagnostics, options, null, units).call())) {
                    return problems;
                }
            }
            for (javax.tools.Diagnostic<? extends javax.tools.JavaFileObject> diagnostic : diagnostics.getDiagnostics()) {
                if (diagnostic.getKind() != javax.tools.Diagnostic.Kind.ERROR) continue;
                String name = diagnostic.getSource() == null ? null
                        : namesByFile.get(diagnostic.getSource().toUri().getPath());
                String message = diagnostic.getMessage(java.util.Locale.ROOT).lines().map(String::strip)
                        .collect(Collectors.joining(" "));
                if (name != null) {
                    problems.putIfAbsent(name, message);
                }
            }
            if (problems.isEmpty()) {
                // The run failed without blaming one of the renderers: none of them can be trusted.
                sources.keySet().forEach(name -> problems.put(name, "compilation failed"));
            }
            return problems;
        } finally {
            try (java.util.stream.Stream<Path> walk = Files.walk(directory)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    private static String trialClasspath(List<Path> classpath) {
        List<String> entries = new ArrayList<>();
        entries.add(codeSource(dev.harmonia.core.render.CompiledRuntime.class));
        entries.add(codeSource(dev.harmonia.api.registry.CompiledTemplate.class));
        classpath.forEach(path -> entries.add(path.toString()));
        return String.join(java.io.File.pathSeparator, entries);
    }

    /** Above this many lines a renderer may exceed the JVM limit of 64 KiB of bytecode per method. */
    private static final int TRIAL_COMPILE_LINES = 3000;

    /**
     * Returns null when the generated source compiles, otherwise a short reason. Typed renderers refer to the
     * application's model classes, so {@code classpath} must hold them.
     */
    static String fitsInAClass(String source, String packageName, String simpleName, List<Path> classpath)
            throws IOException {
        if (source.lines().count() < TRIAL_COMPILE_LINES) {
            return null;
        }
        javax.tools.JavaCompiler compiler = javax.tools.ToolProvider.getSystemJavaCompiler();
        if (compiler == null) {
            return null;
        }
        Path directory = Files.createTempDirectory("harmonia-trial");
        try {
            Path file = directory.resolve(simpleName + ".java");
            Files.writeString(file, source);
            java.io.ByteArrayOutputStream errors = new java.io.ByteArrayOutputStream();
            int status = compiler.run(null, null, errors, "-proc:none", "-classpath", trialClasspath(classpath),
                    "-d", directory.toString(), file.toString());
            if (status == 0) {
                return null;
            }
            return errors.toString().contains("code too large") ? "code too large" : "compilation failed";
        } finally {
            try (java.util.stream.Stream<Path> walk = Files.walk(directory)) {
                walk.sorted(java.util.Comparator.reverseOrder()).forEach(path -> path.toFile().delete());
            }
        }
    }

    private static String codeSource(Class<?> type) {
        try {
            return Path.of(type.getProtectionDomain().getCodeSource().getLocation().toURI()).toString();
        } catch (java.net.URISyntaxException exception) {
            throw new IllegalStateException(exception);
        }
    }

    private void writeJava(String className, String source) throws IOException {
        Path path = request.sourceDirectory().resolve(className.replace('.', '/') + ".java");
        Files.createDirectories(path.getParent());
        Files.writeString(path, source);
    }

    private void writeNativeResourceMetadata(String stem, List<String> resources) throws IOException {
        Path path = request.serviceDirectory().resolve(
                "META-INF/native-image/dev.harmonia/" + stem + "/resource-config.json");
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
            List<RegistryDiscovery.Declaration> declarations = new ArrayList<>();
            for (int index = 0, count = data.readInt(); index < count; index++) {
                String name = data.readUTF();
                String javaType = data.readUTF();
                String template = data.readUTF();
                List<RegistryDiscovery.Parameter> parameters = new ArrayList<>();
                for (int parameter = 0, total = data.readInt(); parameter < total; parameter++) {
                    parameters.add(new RegistryDiscovery.Parameter(
                            data.readUTF(), data.readUTF(), data.readBoolean(), data.readBoolean(), data.readUTF()));
                }
                declarations.add(new RegistryDiscovery.Declaration(name, javaType, template, parameters));
            }
            List<RegistryDiscovery.Registry> registries = new ArrayList<>();
            for (int index = 0, count = data.readInt(); index < count; index++) {
                String moduleId = data.readUTF();
                String className = data.readUTF();
                int major = data.readInt();
                int minor = data.readInt();
                List<ComponentContract> components = new ArrayList<>();
                for (int component = 0, total = data.readInt(); component < total; component++) {
                    components.add(readComponent(data));
                }
                registries.add(new RegistryDiscovery.Registry(
                        moduleId,
                        className,
                        major,
                        minor,
                        components,
                        readStaticTypes(data),
                        readEntryPoints(data)));
            }
            Map<String, Map<String, String>> javaAccess = new java.util.TreeMap<>();
            for (int type = 0, types = data.readInt(); type < types; type++) {
                String signature = data.readUTF();
                Map<String, String> members = new java.util.TreeMap<>();
                for (int member = 0, total = data.readInt(); member < total; member++) {
                    members.put(data.readUTF(), data.readUTF());
                }
                javaAccess.put(signature, members);
            }
            return new Snapshot(accessorRegistry, declarations, staticTypes, entryPoints, registries, javaAccess);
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
                throw new GenerationException(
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
                throw new GenerationException(
                        "ENTRY_POINT_INVALID: duplicate template entry point for "
                                + candidate.templatePath());
            }
        }
        return List.copyOf(result.values());
    }

    private record Snapshot(
            String accessorRegistry,
            List<RegistryDiscovery.Declaration> declarations,
            List<StaticTypeContract> staticTypes,
            List<TemplateEntryPointContract> entryPoints,
            List<RegistryDiscovery.Registry> dependencies,
            Map<String, Map<String, String>> javaAccess) {
    }
}
