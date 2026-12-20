package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.CompiledTemplate;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.SlotContract;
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
import java.util.Optional;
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

    /**
     * Slot contents become separate generated methods that read the loop variables from the caller's frame:
     * a named fill, the implicit slot, a call nested in a fill, and a fragment that redefines {@code it}.
     */
    private static final String FRAGMENTS = """
            <section comp:each="it : ${items}"><comp:box n="${it.name}"><comp:fill slot="head"><b>${it.name}</b><comp:box><i>${it.qty}</i></comp:box></comp:fill>${it.price}<span comp:each="it : ${beans}">${it.label}</span></comp:box></section>
            """;

    private static final String BOX = """
            <div comp:attr-data-n="${n}"><comp:slot name="head">no head</comp:slot>|<comp:slot name="default">empty</comp:slot></div>
            """;

    private static final ComponentContract BOX_CONTRACT = new ComponentContract(
            "box", "test.Box", "components/box.html",
            SourceResource.of("components/box.html", BOX, ResourceOrigin.APPLICATION, null).sha256(),
            List.of(new ParameterContract("n", "java.lang.String", false, ParameterContract.DefaultKind.LITERAL,
                    Optional.of(""), Optional.empty())),
            List.of(new SlotContract("head", false, true), new SlotContract("default", false, true)),
            List.of());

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
    void slotContentReadsTheCallersLoopVariablesDirectly() {
        String source = generate(FRAGMENTS, true);

        assertTrue(source.contains("private void f0("), source);
        // Every generic read is the fallback of a typed one: none is left for it.name, it.qty, it.price, it.label.
        assertFalse(source.contains(" = rt.read("), source);
        assertTrue(source.contains(").qty()") && source.contains(").price()") && source.contains(".getLabel()"), source);
    }

    @Test
    void slotContentMatchesInterpreterOnValidAndUnexpectedValues(@TempDir Path directory) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("items", Arrays.asList(
                new Line("a<", true, 1, new BigDecimal("1.50"), null), null, Map.of("name", "m", "qty", 2), "plain"));
        variables.put("beans", Arrays.asList(new Bean("l1", true, "k"), new SubBean("s", true, "c"), null));

        String expected = assertSameOutcomeUnderEveryPolicy(directory, FRAGMENTS, variables);

        variables.put("items", List.of(new Line("a<", true, 1, new BigDecimal("1.50"), null)));
        variables.put("beans", List.of(new Bean("l1", true, "k")));
        String valid = assertSameOutcomeUnderEveryPolicy(directory, FRAGMENTS, variables);
        assertTrue(valid.contains("<b>a&lt;</b>") && valid.contains("<i>1</i>") && valid.contains("1.5")
                && valid.contains("<span>l1</span>") && valid.contains("data-n=\"a&lt;\""), valid);
        assertFalse(expected.isEmpty());
    }

    @Test
    void numbersAndBooleansSkipEscapingAndEverythingElseIsEscaped(@TempDir Path directory) throws Exception {
        String page = """
                <ul><li comp:each="v : ${values}">${v}|<b comp:text="${v}">t</b><i comp:attr-data-v="${v}">a</i></li></ul>
                """;
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("values", Arrays.asList(42, -7L, (short) 3, (byte) 1, true, false, 1.5d, Double.NaN,
                Float.NEGATIVE_INFINITY, new BigDecimal("12.50"), new java.math.BigInteger("-99"), new Unsafe(),
                "a<b\"", Map.of("k", "<m>"), null));

        String outcome = assertSameOutcomeUnderEveryPolicy(directory, page, variables);

        assertTrue(outcome.contains("<li>42|<b>42</b><i data-v=\"42\">a</i></li>")
                && outcome.contains("<li>12.5|<b>12.5</b>") && outcome.contains("<li>NaN|")
                && outcome.contains("<li>false|<b>false</b><i>a</i></li>"), outcome);
        // A Number subclass is not trusted: its text is escaped.
        assertTrue(outcome.contains("<li>&lt;n&gt;&amp;|<b>&lt;n&gt;&amp;</b><i data-v=\"&lt;n&gt;&amp;\">"), outcome);
        assertTrue(outcome.contains("<li>a&lt;b&quot;|") || outcome.contains("<li>a&lt;b\"|"), outcome);
        assertTrue(generate(page, false).contains("CompiledRuntime.appendText(out, ")
                && generate(page, false).contains("CompiledRuntime.appendAttribute(out, "), "the fast path is generated");
    }

    /** A number whose text needs escaping. */
    private static final class Unsafe extends Number {
        private static final long serialVersionUID = 1L;

        @Override
        public int intValue() {
            return 0;
        }

        @Override
        public long longValue() {
            return 0;
        }

        @Override
        public float floatValue() {
            return 0;
        }

        @Override
        public double doubleValue() {
            return 0;
        }

        @Override
        public String toString() {
            return "<n>&";
        }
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
        Map<String, SourceResource> resources = Map.of("page.html", page,
                "components/box.html", SourceResource.of("components/box.html", BOX, ResourceOrigin.APPLICATION, null));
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
                return List.of(BOX_CONTRACT);
            }

            public ModelAccessorRegistry accessors() {
                return TypedModels.ACCESSORS;
            }

            public List<String> templateResources() {
                return List.of("page.html", "components/box.html");
            }

            public List<CompiledTemplate> compiledTemplates() {
                return compiled;
            }
        };
    }
}
