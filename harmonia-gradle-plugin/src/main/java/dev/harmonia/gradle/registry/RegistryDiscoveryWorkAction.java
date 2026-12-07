package dev.harmonia.gradle.registry;

import org.gradle.api.logging.Logger;
import org.gradle.api.logging.Logging;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import java.io.DataOutputStream;
import java.io.IOException;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.ServiceLoader;
import org.gradle.api.file.RegularFileProperty;
import org.gradle.api.provider.Property;
import org.gradle.workers.WorkAction;
import org.gradle.workers.WorkParameters;

/**
 * The only ServiceLoader and reflective class loading in the build pipeline. This action runs in
 * Gradle classloader isolation; its binary snapshot is consumed only by registry generation.
 */
public abstract class RegistryDiscoveryWorkAction implements WorkAction<RegistryDiscoveryWorkAction.Parameters> {
    private static final Logger LOGGER = Logging.getLogger(RegistryDiscoveryWorkAction.class);

    public interface Parameters extends WorkParameters {
        RegularFileProperty getOutputFile();

        Property<String> getDeclarationRegistryClass();
    }

    @Override
    public void execute() {
        try {
            String declarationRegistryClass = getParameters().getDeclarationRegistryClass().get();
            List<Declaration> declarations = declarations(declarationRegistryClass);
            List<StaticTypeContract> staticTypes = staticTypes(declarationRegistryClass);
            List<TemplateEntryPointContract> entryPoints = entryPoints(declarationRegistryClass);
            List<Registry> dependencies = dependencies();
            try (DataOutputStream output = new DataOutputStream(Files.newOutputStream(
                    getParameters().getOutputFile().get().getAsFile().toPath()))) {
                output.writeUTF(accessorRegistry(declarationRegistryClass));
                writeStaticTypes(output, staticTypes);
                writeEntryPoints(output, entryPoints);
                output.writeInt(declarations.size());
                for (Declaration declaration : declarations) writeDeclaration(output, declaration);
                output.writeInt(dependencies.size());
                for (Registry registry : dependencies) writeRegistry(output, registry);
            }
        } catch (IOException exception) {
            throw new IllegalStateException("Unable to write Harmonia registry discovery results", exception);
        }
    }

    private static List<StaticTypeContract> staticTypes(String declarationRegistryClass) {
        try {
            Class<?> type = Class.forName(declarationRegistryClass);
            List<?> values = (List<?>) type.getMethod("staticTypes").invoke(null);
            List<StaticTypeContract> result = new ArrayList<>();
            for (Object value : values) {
                List<StaticMemberContract> members = new ArrayList<>();
                for (Object member : (List<?>) invoke(value, "members")) {
                    members.add(new StaticMemberContract(
                            string(member, "name"),
                            StaticMemberContract.Kind.valueOf(string(member, "kind")),
                            strings((List<?>) invoke(member, "argumentTypes")),
                            string(member, "returnType")));
                }
                result.add(new StaticTypeContract(string(value, "typeSignature"), members));
            }
            return result.stream().sorted(Comparator.comparing(StaticTypeContract::typeSignature)).toList();
        } catch (ClassNotFoundException exception) {
            LOGGER.debug("Harmonia declaration registry {} not found; assuming no declarations", declarationRegistryClass, exception);
            return List.of();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to load current Harmonia static type declarations", exception);
        }
    }

    private static List<TemplateEntryPointContract> entryPoints(String declarationRegistryClass) {
        try {
            Class<?> type = Class.forName(declarationRegistryClass);
            List<?> values = (List<?>) type.getMethod("entryPoints").invoke(null);
            List<TemplateEntryPointContract> result = new ArrayList<>();
            for (Object value : values) {
                List<RootVariableContract> roots = new ArrayList<>();
                for (Object root : (List<?>) invoke(value, "roots")) {
                    roots.add(new RootVariableContract(
                            string(root, "name"), string(root, "type"), bool(root, "required")));
                }
                result.add(new TemplateEntryPointContract(
                        string(value, "templatePath"), string(value, "modelType"), roots));
            }
            return result.stream().sorted(Comparator.comparing(TemplateEntryPointContract::templatePath)).toList();
        } catch (ClassNotFoundException exception) {
            LOGGER.debug("Harmonia declaration registry {} not found; assuming no declarations", declarationRegistryClass, exception);
            return List.of();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to load current Harmonia entry-point declarations", exception);
        }
    }

    private static List<Declaration> declarations(String declarationRegistryClass) {
        try {
            Class<?> type = Class.forName(declarationRegistryClass);
            Method method = type.getMethod("declarations");
            List<?> values = (List<?>) method.invoke(null);
            List<Declaration> result = new ArrayList<>();
            for (Object value : values) {
                result.add(new Declaration(
                        string(value, "name"), string(value, "javaType"), string(value, "template"),
                        parameters((List<?>) invoke(value, "parameters"))));
            }
            return result.stream().sorted(Comparator.comparing(Declaration::name)).toList();
        } catch (ClassNotFoundException exception) {
            LOGGER.debug("Harmonia declaration registry {} not found; assuming no declarations", declarationRegistryClass, exception);
            return List.of();
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to load current Harmonia component declarations", exception);
        }
    }

    private static String accessorRegistry(String declarationRegistryClass) {
        try {
            Class<?> type = Class.forName(declarationRegistryClass);
            return (String) type.getField("ACCESSORS").get(null);
        } catch (ClassNotFoundException exception) {
            LOGGER.debug("Harmonia declaration registry {} not found; assuming no declarations", declarationRegistryClass, exception);
            return "";
        } catch (ReflectiveOperationException exception) {
            throw new IllegalStateException("Unable to load current Harmonia accessor registry", exception);
        }
    }

    private static List<Parameter> parameters(List<?> values) {
        List<Parameter> result = new ArrayList<>();
        for (Object value : values) {
            result.add(new Parameter(
                    string(value, "name"), string(value, "type"), bool(value, "required"),
                    bool(value, "hasDefault"), string(value, "defaultValue")));
        }
        return result;
    }

    private static List<Registry> dependencies() {
        List<Registry> result = new ArrayList<>();
        for (ComponentRegistryProvider provider : ServiceLoader.load(ComponentRegistryProvider.class)) {
            ComponentRegistry registry = provider.registry();
            result.add(new Registry(
                    registry.moduleId(), registry.getClass().getName(), registry.version().major(), registry.version().minor(),
                    registry.components(), registry.staticTypes().types(), registry.templateEntryPoints()));
        }
        return result.stream().sorted(Comparator.comparing(Registry::moduleId)).toList();
    }

    private static Object invoke(Object value, String name) {
        try {
            return value.getClass().getMethod(name).invoke(value);
        } catch (IllegalAccessException | InvocationTargetException | NoSuchMethodException exception) {
            throw new IllegalStateException("Invalid generated declaration registry", exception);
        }
    }

    private static String string(Object value, String name) {
        return (String) invoke(value, name);
    }

    private static boolean bool(Object value, String name) {
        return (boolean) invoke(value, name);
    }

    private static List<String> strings(List<?> values) {
        return values.stream().map(String.class::cast).toList();
    }

    private static void writeDeclaration(DataOutputStream output, Declaration declaration) throws IOException {
        output.writeUTF(declaration.name());
        output.writeUTF(declaration.javaType());
        output.writeUTF(declaration.templatePath());
        output.writeInt(declaration.parameters().size());
        for (Parameter parameter : declaration.parameters()) {
            output.writeUTF(parameter.name());
            output.writeUTF(parameter.type());
            output.writeBoolean(parameter.required());
            output.writeBoolean(parameter.hasDefault());
            output.writeUTF(parameter.defaultValue());
        }
    }

    private static void writeRegistry(DataOutputStream output, Registry registry) throws IOException {
        output.writeUTF(registry.moduleId());
        output.writeUTF(registry.className());
        output.writeInt(registry.major());
        output.writeInt(registry.minor());
        output.writeInt(registry.components().size());
        for (ComponentContract component : registry.components()) {
            output.writeUTF(component.name());
            output.writeUTF(component.javaType());
            output.writeUTF(component.templatePath());
            output.writeUTF(component.templateDigest());
            output.writeInt(component.parameters().size());
            for (ParameterContract parameter : component.parameters()) {
                output.writeUTF(parameter.name());
                output.writeUTF(parameter.typeSignature());
                output.writeBoolean(parameter.required());
                output.writeUTF(parameter.defaultKind().name());
                output.writeBoolean(parameter.defaultValue().isPresent());
                if (parameter.defaultValue().isPresent()) output.writeUTF(parameter.defaultValue().orElseThrow());
                output.writeBoolean(parameter.accessorType().isPresent());
                if (parameter.accessorType().isPresent()) output.writeUTF(parameter.accessorType().orElseThrow());
            }
            output.writeInt(component.slots().size());
            for (SlotContract slot : component.slots()) {
                output.writeUTF(slot.name());
                output.writeBoolean(slot.required());
                output.writeBoolean(slot.hasFallback());
            }
            output.writeInt(component.dependencies().size());
            for (String dependency : component.dependencies()) output.writeUTF(dependency);
        }
        writeStaticTypes(output, registry.staticTypes());
        writeEntryPoints(output, registry.entryPoints());
    }

    private static void writeStaticTypes(DataOutputStream output, List<StaticTypeContract> staticTypes)
            throws IOException {
        output.writeInt(staticTypes.size());
        for (StaticTypeContract type : staticTypes) {
            output.writeUTF(type.typeSignature());
            output.writeInt(type.members().size());
            for (StaticMemberContract member : type.members()) {
                output.writeUTF(member.name());
                output.writeUTF(member.kind().name());
                output.writeInt(member.argumentTypes().size());
                for (String argument : member.argumentTypes()) {
                    output.writeUTF(argument);
                }
                output.writeUTF(member.returnType());
            }
        }
    }

    private static void writeEntryPoints(
            DataOutputStream output, List<TemplateEntryPointContract> entryPoints) throws IOException {
        output.writeInt(entryPoints.size());
        for (TemplateEntryPointContract entryPoint : entryPoints) {
            output.writeUTF(entryPoint.templatePath());
            output.writeUTF(entryPoint.modelType());
            output.writeInt(entryPoint.roots().size());
            for (RootVariableContract root : entryPoint.roots()) {
                output.writeUTF(root.name());
                output.writeUTF(root.typeSignature());
                output.writeBoolean(root.required());
            }
        }
    }

    public record Declaration(String name, String javaType, String templatePath, List<Parameter> parameters) {
        public Declaration {
            parameters = List.copyOf(parameters);
        }
    }

    public record Parameter(String name, String type, boolean required, boolean hasDefault, String defaultValue) {
    }

    public record Registry(
            String moduleId,
            String className,
            int major,
            int minor,
            List<ComponentContract> components,
            List<StaticTypeContract> staticTypes,
            List<TemplateEntryPointContract> entryPoints) {
        public Registry {
            components = List.copyOf(components);
            staticTypes = List.copyOf(staticTypes);
            entryPoints = List.copyOf(entryPoints);
        }
    }
}
