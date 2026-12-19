package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.CompiledTemplate;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderDiagnosticSink;
import dev.harmonia.api.render.UnresolvedValuePolicy;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.render.CompiledProgramGenerator;
import dev.harmonia.core.render.program.RenderProgramCompiler;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/** Component calls between compiled renderers give the interpreter's output, whatever the parameters hold. */
class CompiledComponentCallTest {
    private static final String CARD = """
            <article comp:attr-data-tone="${tone}"><h2 comp:text="${title}">t</h2><comp:slot name="head">fallback head</comp:slot><div><comp:slot name="default">empty</comp:slot></div></article>
            """;

    private static final String PAGE = """
            <section comp:each="it, st : ${items}">
            <comp:card title="${it.name}" tone="${it.tone}">${st.count}:${it.name}<comp:fill slot="head"><b>${it.name}</b></comp:fill></comp:card>
            <comp:card title="${it.name}">plain</comp:card>
            <comp:card title="T ${it.name}" tone="${it.tone ?: 'none'}"></comp:card>
            <comp:card title="${missing}" tone="x"></comp:card>
            </section>
            """;

    private static final ComponentContract CARD_CONTRACT = new ComponentContract(
            "card", "test.Card", "components/card.html", resource("components/card.html", CARD).sha256(),
            List.of(
                    new ParameterContract("title", "java.lang.String", true, ParameterContract.DefaultKind.NONE,
                            Optional.empty(), Optional.empty()),
                    new ParameterContract("tone", "java.lang.String", false, ParameterContract.DefaultKind.LITERAL,
                            Optional.of("ok"), Optional.empty())),
            List.of(new SlotContract("head", false, true), new SlotContract("default", false, true)),
            List.of());

    @Test
    void compiledCallsMatchTheInterpreterUnderEveryPolicy(@TempDir Path directory) throws Exception {
        Map<String, SourceResource> resources = new LinkedHashMap<>();
        resources.put("page.html", resource("page.html", PAGE));
        resources.put("components/card.html", resource("components/card.html", CARD));
        List<CompiledTemplate> compiled = compile(directory, resources);
        HarmoniaTemplateEngine interpreted = new HarmoniaTemplateEngine(resources, registry(List.of()), false);
        HarmoniaTemplateEngine generated = new HarmoniaTemplateEngine(resources, registry(compiled), true);

        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("items", List.of(Map.of("name", "a<1>", "tone", "warn"), Map.of("name", "b")));
        for (UnresolvedValuePolicy policy : UnresolvedValuePolicy.values()) {
            RenderContext context = new RenderContext(
                    variables, Locale.ROOT, policy, RenderDiagnosticSink.NO_OP, MessageResolver.NONE);
            String expected = outcome(interpreted, context);
            assertEquals(expected, outcome(generated, context), policy.name());
            if (policy == UnresolvedValuePolicy.EMPTY) {
                assertTrue(expected.contains("data-tone=\"warn\"") && expected.contains("data-tone=\"ok\"")
                        && expected.contains("<h2>T b</h2>") && expected.contains("<b>a&lt;1&gt;</b>")
                        && expected.contains("<div>1:a&lt;1&gt;</div>") && expected.contains("fallback head"),
                        expected);
            }
        }
    }

    private static String outcome(HarmoniaTemplateEngine engine, RenderContext context) {
        try {
            return engine.renderTemplate("page.html", context);
        } catch (RuntimeException failure) {
            return failure.getClass().getName() + ": " + failure.getMessage();
        }
    }

    private static List<CompiledTemplate> compile(Path directory, Map<String, SourceResource> resources)
            throws Exception {
        List<String> names = new ArrayList<>();
        List<String> files = new ArrayList<>();
        int index = 0;
        for (SourceResource resource : resources.values()) {
            String name = "Page" + index++;
            String source = new CompiledProgramGenerator().generate(
                    new RenderProgramCompiler(new ExpressionParser()).compile(new HtmlTemplateParser().parse(resource)),
                    "gen", name);
            Path file = directory.resolve("gen/" + name + ".java");
            Files.createDirectories(file.getParent());
            Files.writeString(file, source);
            names.add("gen." + name);
            files.add(file.toString());
        }
        List<String> arguments = new ArrayList<>(List.of("-cp", System.getProperty("java.class.path"),
                "-d", directory.toString()));
        arguments.addAll(files);
        assertEquals(0, ToolProvider.getSystemJavaCompiler().run(null, null, null, arguments.toArray(String[]::new)));
        URLClassLoader loader = new URLClassLoader(new URL[] {directory.toUri().toURL()},
                CompiledComponentCallTest.class.getClassLoader());
        List<CompiledTemplate> result = new ArrayList<>();
        for (String name : names) {
            result.add((CompiledTemplate) loader.loadClass(name).getDeclaredConstructor().newInstance());
        }
        return result;
    }

    private static SourceResource resource(String path, String content) {
        return SourceResource.of(path, content, ResourceOrigin.APPLICATION, null);
    }

    private static ComponentRegistry registry(List<CompiledTemplate> compiled) {
        return new ComponentRegistry() {
            public RegistryVersion version() {
                return new RegistryVersion(1, 0);
            }

            public String moduleId() {
                return "test";
            }

            public List<ComponentContract> components() {
                return List.of(CARD_CONTRACT);
            }

            public ModelAccessorRegistry accessors() {
                return type -> Optional.empty();
            }

            public List<String> templateResources() {
                return List.of("page.html", "components/card.html");
            }

            public List<CompiledTemplate> compiledTemplates() {
                return compiled;
            }
        };
    }
}
