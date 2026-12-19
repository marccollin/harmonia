package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.CompiledTemplate;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderDiagnosticSink;
import dev.harmonia.api.render.UnresolvedValuePolicy;
import dev.harmonia.buildtools.typed.TypedModels;
import dev.harmonia.buildtools.typed.TypedModels.Bean;
import dev.harmonia.buildtools.typed.TypedModels.Boom;
import dev.harmonia.buildtools.typed.TypedModels.Line;
import dev.harmonia.buildtools.typed.TypedModels.SubBean;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.render.CompiledProgramGenerator;
import dev.harmonia.core.render.CompiledTypes;
import dev.harmonia.core.render.program.RenderProgramCompiler;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.validation.TemplateTypeValidator;
import java.math.BigDecimal;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

/**
 * Typed property reads in compiled renderers: when the build knows a value's type, the generated code calls
 * the model directly, guarded by an exact-class check, and otherwise behaves exactly like the interpreter.
 */
class TypedCompiledTemplateTest {
    private static final String PAGE = """
            <h1 comp:text="${title}">t</h1>
            <p>${line.name}|${line.flag}|${line.qty}|${line.price}|${line.nullable}</p>
            <p comp:if="${line.flag}" comp:text="${line.name}">x</p><p comp:unless="${line.flag}">off</p>
            <p comp:text="${line.qty + 1}">q</p><p comp:text="${line.nullable ?: 'none'}">n</p>
            <ul><li comp:each="it, st : ${items}" comp:attr-data-n="${it.name}" comp:class-on="${it.flag}">${it.name} ${it.qty} ${it.price}<b comp:if="${it.flag}">!</b><i comp:unless="${it.flag}" comp:text="${st.count}">c</i></li></ul>
            <ol><li comp:each="b : ${beans}">${b.label}/${b.active}/${b.code}</li></ol>
            <p comp:with="w=${line}">${w.name}</p>
            <p>${bean.label} ${bean.active} ${bean.code}</p>
            """;

    private static final List<RootVariableContract> ROOTS = List.of(
            new RootVariableContract("title", "java.lang.String", true),
            new RootVariableContract("line", TypedModels.LINE, true),
            new RootVariableContract("bean", TypedModels.BEAN, true),
            new RootVariableContract("items", "java.util.List<" + TypedModels.LINE + ">", true),
            new RootVariableContract("beans", "java.util.List<" + TypedModels.BEAN + ">", true),
            new RootVariableContract("boom", TypedModels.BOOM, true));

    @Test
    void typedReadsAreGeneratedForKnownTypes() {
        String source = generate(PAGE, true);

        assertTrue(source.contains("getClass() == dev.harmonia.buildtools.typed.TypedModels.Line.class"), source);
        assertTrue(source.contains("((dev.harmonia.buildtools.typed.TypedModels.Line) v0).name()"), source);
        assertTrue(source.contains(".getLabel()") && source.contains(".isActive()") && source.contains(").code"), source);
        assertFalse(generate(PAGE, false).contains("TypedModels"), "no typed reads without type information");
    }

    @Test
    void typedRendererMatchesInterpreterOnValidModels(@TempDir Path directory) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("title", "Lines & <beans>");
        variables.put("line", new Line("first <1>", true, 41, new BigDecimal("12.50"), null));
        variables.put("bean", new Bean("label \"q\"", false, "c&d"));
        variables.put("items", List.of(
                new Line("a", true, 1, new BigDecimal("1.00"), "x"),
                new Line("b<", false, 200, new BigDecimal("3"), null)));
        variables.put("beans", List.of(new Bean("l1", true, "k1"), new Bean("l2", false, null)));
        variables.put("boom", new Boom("never read"));

        String expected = assertSameOutcomeUnderEveryPolicy(directory, PAGE, variables);

        assertTrue(expected.contains("<p>first &lt;1&gt;|true|41|12.5|</p>"), expected);
        assertTrue(expected.contains("data-n=\"b&lt;\"") && expected.contains("l2/false/</li>"), expected);
    }

    @Test
    void typedRendererMatchesInterpreterOnNullsSubclassesAndForeignValues(@TempDir Path directory) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("title", null);
        variables.put("line", null);
        variables.put("bean", new SubBean("s", true, "c"));
        variables.put("items", Arrays.asList(
                new Line("ok", true, 1, BigDecimal.ONE, null), null, Map.of("name", "from a map", "flag", true),
                "plain"));
        variables.put("beans", Arrays.asList(new SubBean("s", true, "c"), new Bean("b", true, "c"), null));
        variables.put("boom", new Boom("never read"));

        assertSameOutcomeUnderEveryPolicy(directory, PAGE, variables);
    }

    @Test
    void exceptionsThrownByTheModelPropagateUnchanged(@TempDir Path directory) throws Exception {
        String page = "<p comp:text=\"${boom.v}\">v</p>";
        Map<String, Object> variables = Map.of("boom", new Boom("x"));

        String outcome = assertSameOutcomeUnderEveryPolicy(directory, page, variables);

        assertTrue(outcome.contains("boom"), outcome);
        assertTrue(generate(page, true).contains(").v()"), "the read must go through the typed path");
    }

    /** Renders with the interpreter and with the typed renderer under every policy; returns the THROW outcome. */
    private static String assertSameOutcomeUnderEveryPolicy(Path directory, String html, Map<String, Object> variables)
            throws Exception {
        SourceResource page = resource(html);
        Map<String, SourceResource> resources = Map.of("page.html", page);
        HarmoniaTemplateEngine interpreted = new HarmoniaTemplateEngine(resources, registry(List.of()), false);
        HarmoniaTemplateEngine typed = new HarmoniaTemplateEngine(resources, registry(compile(directory, html)), true);
        String strict = null;
        for (UnresolvedValuePolicy policy : UnresolvedValuePolicy.values()) {
            RenderContext context = new RenderContext(
                    variables, Locale.ROOT, policy, RenderDiagnosticSink.NO_OP, MessageResolver.NONE);
            String expected = outcome(interpreted, context);
            assertEquals(expected, outcome(typed, context), policy.name());
            if (policy == UnresolvedValuePolicy.THROW) {
                strict = expected;
            }
        }
        return strict;
    }

    private static String generate(String html, boolean typed) {
        CompiledTypes types = typed ? types() : CompiledTypes.none();
        return new CompiledProgramGenerator().generate(
                new RenderProgramCompiler(new ExpressionParser()).compile(new HtmlTemplateParser().parse(resource(html))),
                "gen", "Page", types);
    }

    private static CompiledTypes types() {
        TemplateTypeValidator validator = new TemplateTypeValidator(
                StaticTypeRegistry.of(TypedModels.staticTypes()), List.of(),
                List.of(new TemplateEntryPointContract("page.html", "test.Page", ROOTS)));
        return new CompiledTypes(validator.types(), validator.rootTypes("page.html").orElseThrow(),
                TypedModels.javaAccess());
    }

    private static List<CompiledTemplate> compile(Path directory, String html) throws Exception {
        Path output = Files.createTempDirectory(directory, "classes");
        String source = generate(html, true);
        Path file = output.resolve("gen/Page.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
        int status = ToolProvider.getSystemJavaCompiler().run(null, null, null,
                "-cp", System.getProperty("java.class.path"), "-d", output.toString(), file.toString());
        assertEquals(0, status, source);
        URLClassLoader loader = new URLClassLoader(new URL[] {output.toUri().toURL()},
                TypedCompiledTemplateTest.class.getClassLoader());
        return List.of((CompiledTemplate) loader.loadClass("gen.Page").getDeclaredConstructor().newInstance());
    }

    private static String outcome(HarmoniaTemplateEngine engine, RenderContext context) {
        try {
            return engine.renderTemplate("page.html", context);
        } catch (RuntimeException failure) {
            return failure.getClass().getName() + ": " + failure.getMessage();
        }
    }

    private static SourceResource resource(String content) {
        return SourceResource.of("page.html", content, ResourceOrigin.APPLICATION, null);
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
                return List.of();
            }

            public ModelAccessorRegistry accessors() {
                return TypedModels.ACCESSORS;
            }

            public List<String> templateResources() {
                return List.of("page.html");
            }

            public List<CompiledTemplate> compiledTemplates() {
                return compiled;
            }
        };
    }
}
