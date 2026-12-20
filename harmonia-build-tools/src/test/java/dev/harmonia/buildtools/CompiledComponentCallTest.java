package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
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
import dev.harmonia.core.render.CompiledCalls;
import dev.harmonia.core.render.CompiledProgramGenerator;
import dev.harmonia.core.render.CompiledTypes;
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

/**
 * Component calls between compiled renderers, direct or through the runtime, give the interpreter's output,
 * whatever the parameters hold, and the engine links a direct call only to the component it was generated for.
 */
class CompiledComponentCallTest {
    private static final String CARD = """
            <article comp:attr-data-tone="${tone}"><h2 comp:text="${title}">t</h2><comp:slot name="head">fallback head</comp:slot><div><comp:slot name="default">empty</comp:slot></div></article>
            """;

    private static final String BADGE = """
            <span comp:attr-data-count="${count}" comp:attr-data-note="${note}">${label}|${extra}</span>
            """;

    /** A component that calls another one and forwards its own slot, which only the runtime resolves. */
    private static final String PANEL = """
            <section><comp:card title="${heading}"><comp:fill slot="head"><comp:slot name="head"></comp:slot></comp:fill>panel body</comp:card><comp:badge label="${heading}" extra="p"></comp:badge></section>
            """;

    /**
     * A component whose body hands work to the runtime: the loop and the index need its frame, which a direct
     * call does not pass and the body builds.
     */
    private static final String LIST = """
            <ol comp:each="v, s : ${values}"><li>${s.count}:${v.name}</li></ol><p>${values[1].name}</p><comp:slot name="default">none</comp:slot>
            """;

    private static final String PAGE = """
            <section comp:each="it, st : ${items}">
            <comp:card title="${it.name}" tone="${it.tone}">${st.count}:${it.name}<comp:fill slot="head"><b>${it.name}</b><comp:badge label="${it.name}" extra="x"></comp:badge></comp:fill></comp:card>
            <comp:card title="${it.name}">plain</comp:card>
            <comp:card title="T ${it.name}" tone="${it.tone ?: 'none'}"></comp:card>
            <comp:card title="${missing}" tone="x"></comp:card>
            <comp:card title="${it.name}" tone="lit"><comp:fill slot="head"></comp:fill></comp:card>
            <comp:badge label="${it.name}" extra="${it.tone}"></comp:badge>
            <comp:badge label="${it.name}"></comp:badge>
            <comp:panel heading="${it.name}"><comp:fill slot="head"><i>${it.tone}</i></comp:fill></comp:panel>
            <comp:panel heading="${it.name}"></comp:panel>
            <comp:list values="${items}">L ${it.name}</comp:list>
            </section>
            """;

    private static final ComponentContract CARD_CONTRACT = contract("card", "components/card.html", CARD,
            List.of(parameter("title", "java.lang.String", true, ParameterContract.DefaultKind.NONE, null),
                    parameter("tone", "java.lang.String", false, ParameterContract.DefaultKind.LITERAL, "ok")),
            List.of(new SlotContract("head", false, true), new SlotContract("default", false, true)));

    /** Its last parameter has no default: a call that omits it keeps the runtime path. */
    private static final ComponentContract BADGE_CONTRACT = contract("badge", "components/badge.html", BADGE,
            List.of(parameter("label", "java.lang.String", true, ParameterContract.DefaultKind.NONE, null),
                    parameter("count", "int", false, ParameterContract.DefaultKind.LITERAL, "3"),
                    parameter("note", "java.lang.String", false, ParameterContract.DefaultKind.NULL, null),
                    parameter("extra", "java.lang.String", false, ParameterContract.DefaultKind.NONE, null)),
            List.of());

    private static final ComponentContract PANEL_CONTRACT = contract("panel", "components/panel.html", PANEL,
            List.of(parameter("heading", "java.lang.String", true, ParameterContract.DefaultKind.NONE, null)),
            List.of(new SlotContract("head", false, true)));

    private static final ComponentContract LIST_CONTRACT = contract("list", "components/list.html", LIST,
            List.of(parameter("values", "java.util.List<java.lang.Object>", true, ParameterContract.DefaultKind.NONE, null)),
            List.of(new SlotContract("default", false, true)));

    private static final List<ComponentContract> CONTRACTS =
            List.of(CARD_CONTRACT, BADGE_CONTRACT, PANEL_CONTRACT, LIST_CONTRACT);

    private static final Map<String, String> TEMPLATES = templates();

    @Test
    void staticallyValidCallsAreGeneratedDirect() {
        Map<String, String> sources = generated(CONTRACTS);
        String page = sources.get("page.html");

        // Direct: evaluated and literal values, literal and null defaults, an empty fill, a call nested in a fill,
        // the two panel calls and the list call.
        assertEquals(9, count(page, ".direct("), page);
        assertTrue(page.contains("CompiledRuntime.parameterDefault(\"ok\", \"java.lang.String\")")
                && page.contains("CompiledRuntime.parameterDefault(\"3\", \"int\")"), page);
        // One object holds the slots of a call: fragments by index, -1 for the empty fill, and no lambda.
        assertTrue(page.contains("new CallSlots(SLOTS") && page.contains("FRAGMENTS") && page.contains(" = {-1};")
                && !page.contains("output ->"), page);
        // Each direct call keeps the runtime as fallback; only two sites have nothing else: the interpolated
        // title, and the badge that omits extra, which has no default.
        assertEquals(11, count(page, "rt.call("), page);

        String panel = sources.get("components/panel.html");
        // The card call forwards a slot, so it keeps the runtime; the badge call is direct.
        assertEquals(1, count(panel, ".direct("), panel);
        assertTrue(panel.contains("public void direct("), panel);
        // A direct call passes the values as arguments and no frame; the list's body builds it for the runtime.
        String list = sources.get("components/list.html");
        assertTrue(list.contains("Object arg0) throws java.io.IOException {\n    body(rt, null, ctx, out, slots, arg0);")
                && list.contains("(frame != null ? frame : (frame = rt.componentFrame(ctx, PARAMETERS, new Object[] {arg0})))"),
                list);
    }

    @Test
    void directCallsMatchTheInterpreterUnderEveryPolicy(@TempDir Path directory) throws Exception {
        List<CompiledTemplate> compiled = compile(directory, generated(CONTRACTS));

        String expected = assertSameOutcomes(CONTRACTS, compiled, ALL_LINKED);

        assertTrue(expected.contains("data-tone=\"warn\"") && expected.contains("data-tone=\"ok\"")
                && expected.contains("<h2>T b</h2>") && expected.contains("<b>a&lt;1&gt;</b>")
                && expected.contains("<div>1:a&lt;1&gt;</div>") && expected.contains("fallback head")
                && expected.contains("data-count=\"3\"") && expected.contains("<i>warn</i>")
                && expected.contains("panel body") && expected.contains("a&lt;1&gt;|x")
                && expected.contains("<li>2:b</li></ol><p>b</p>L a&lt;1&gt;") && expected.contains("L b"), expected);
    }

    @Test
    void callsAreLinkedWhateverOrderTheLoadedContractsList(@TempDir Path directory) throws Exception {
        List<CompiledTemplate> compiled = compile(directory, generated(CONTRACTS));
        // Generated registries sort parameters and slots by name; the callers were generated in declaration order.
        List<ComponentContract> reordered = CONTRACTS.stream().map(contract -> new ComponentContract(
                contract.name(), contract.javaType(), contract.templatePath(), contract.templateDigest(),
                reversed(contract.parameters()), reversed(contract.slots()), contract.dependencies())).toList();

        assertSameOutcomes(reordered, compiled, ALL_LINKED);
    }

    @Test
    void callsWhoseComponentIsNotLinkedGoThroughTheRuntime(@TempDir Path directory) throws Exception {
        List<CompiledTemplate> compiled = compile(directory, generated(CONTRACTS));

        // The card's renderer is not registered: the card is interpreted and nothing calls it directly.
        List<CompiledTemplate> withoutCard = compiled.stream()
                .filter(template -> !template.templatePath().equals("components/card.html")).toList();
        assertSameOutcomes(CONTRACTS, withoutCard, Map.of("page.html", "badge list panel", "components/panel.html", "badge"));

        // The engine loaded a card contract with another default than the one the callers were generated
        // against: linking it would pass the old default, so the callers keep the runtime path.
        ComponentContract changedCard = contract("card", "components/card.html", CARD,
                List.of(CARD_CONTRACT.parameters().get(0),
                        parameter("tone", "java.lang.String", false, ParameterContract.DefaultKind.LITERAL, "changed")),
                CARD_CONTRACT.slots());
        String outcome = assertSameOutcomes(List.of(changedCard, BADGE_CONTRACT, PANEL_CONTRACT, LIST_CONTRACT), compiled,
                Map.of("page.html", "badge list panel", "components/panel.html", "badge"));
        assertTrue(outcome.contains("data-tone=\"changed\"") && !outcome.contains("data-tone=\"ok\""), outcome);
    }

    @Test
    void callsAreNotLinkedToAComponentThatReadsItsParametersInAnotherOrder(@TempDir Path directory)
            throws Exception {
        Map<String, String> sources = new LinkedHashMap<>(generated(CONTRACTS));
        // The card generated from the same contract with its parameters in another order, as a library built
        // separately could be: same class, same fingerprint, but it reads tone first and title second.
        ComponentContract reordered = new ComponentContract(CARD_CONTRACT.name(), CARD_CONTRACT.javaType(),
                CARD_CONTRACT.templatePath(), CARD_CONTRACT.templateDigest(), reversed(CARD_CONTRACT.parameters()),
                CARD_CONTRACT.slots(), CARD_CONTRACT.dependencies());
        sources.put("components/card.html", generated(List.of(reordered, BADGE_CONTRACT, PANEL_CONTRACT, LIST_CONTRACT))
                .get("components/card.html"));

        assertSameOutcomes(CONTRACTS, compile(directory, sources),
                Map.of("page.html", "badge list panel", "components/panel.html", "badge"));
    }

    @Test
    void callsAreNotLinkedToARendererOfAnotherClass(@TempDir Path directory) throws Exception {
        Map<String, String> sources = new LinkedHashMap<>(generated(CONTRACTS));
        // The same card template generated under another class name, loaded with the others: the engine binds
        // it for the card, but the callers were generated for gen.Page1 and must not be linked to it.
        sources.put("other", sources.get("components/card.html")
                .replace("public final class Page1 ", "public final class Page9 "));
        List<CompiledTemplate> compiled = compile(directory, sources).stream()
                .filter(template -> !template.getClass().getName().equals("gen.Page1")).toList();

        assertSameOutcomes(CONTRACTS, compiled, Map.of("page.html", "badge list panel", "components/panel.html", "badge"));
    }

    /** Components each renderer calls directly when every callee is linked. */
    private static final Map<String, String> ALL_LINKED =
            Map.of("page.html", "badge card list panel", "components/panel.html", "badge");

    /**
     * Renders the page with the interpreter and with the renderers under every policy, checks which components
     * each renderer is linked to, and returns the EMPTY outcome.
     */
    private static String assertSameOutcomes(
            List<ComponentContract> contracts, List<CompiledTemplate> compiled, Map<String, String> linked)
            throws ReflectiveOperationException {
        Map<String, SourceResource> resources = new LinkedHashMap<>();
        TEMPLATES.forEach((path, html) -> resources.put(path, resource(path, html)));
        HarmoniaTemplateEngine interpreted = new HarmoniaTemplateEngine(resources, registry(contracts, List.of()), false);
        HarmoniaTemplateEngine generated = new HarmoniaTemplateEngine(resources, registry(contracts, compiled), true);
        assertEquals(linked, linked(generated));
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("items", List.of(Map.of("name", "a<1>", "tone", "warn"), Map.of("name", "b")));
        String empty = null;
        for (UnresolvedValuePolicy policy : UnresolvedValuePolicy.values()) {
            RenderContext context = new RenderContext(
                    variables, Locale.ROOT, policy, RenderDiagnosticSink.NO_OP, MessageResolver.NONE);
            String expected = outcome(interpreted, context);
            assertEquals(expected, outcome(generated, context), policy.name());
            if (policy == UnresolvedValuePolicy.EMPTY) {
                empty = expected;
            }
        }
        assertFalse(empty.startsWith("dev.harmonia"), empty);
        return empty;
    }

    /**
     * By template, the names of the components its bound renderer is linked to. A call that is not linked renders
     * the same output through the runtime, so only this shows that direct calls are taken.
     */
    private static Map<String, String> linked(HarmoniaTemplateEngine engine) throws ReflectiveOperationException {
        java.lang.reflect.Field executorField = HarmoniaTemplateEngine.class.getDeclaredField("executor");
        executorField.setAccessible(true);
        Object executor = executorField.get(engine);
        java.lang.reflect.Field compiledField = executor.getClass().getDeclaredField("compiled");
        compiledField.setAccessible(true);
        Map<String, String> result = new java.util.TreeMap<>();
        for (Object bound : ((Map<?, ?>) compiledField.get(executor)).values()) {
            java.lang.reflect.Method programAccessor = bound.getClass().getDeclaredMethod("program");
            java.lang.reflect.Method runtimeAccessor = bound.getClass().getDeclaredMethod("runtime");
            programAccessor.setAccessible(true);
            runtimeAccessor.setAccessible(true);
            dev.harmonia.core.render.CompiledProgram program =
                    (dev.harmonia.core.render.CompiledProgram) programAccessor.invoke(bound);
            dev.harmonia.core.render.CompiledRuntime runtime =
                    (dev.harmonia.core.render.CompiledRuntime) runtimeAccessor.invoke(bound);
            List<String> names = new ArrayList<>();
            for (int index = 0; index < program.calleeCount(); index++) {
                if (runtime.callee(index) != null) {
                    names.add(program.calleeName(index));
                }
            }
            if (!names.isEmpty()) {
                names.sort(null);
                result.put(program.templatePath(), String.join(" ", names));
            }
        }
        return result;
    }

    private static String outcome(HarmoniaTemplateEngine engine, RenderContext context) {
        try {
            return engine.renderTemplate("page.html", context);
        } catch (RuntimeException failure) {
            return failure.getClass().getName() + ": " + failure.getMessage();
        }
    }

    /** The source of each template's renderer, with direct calls to every component, as the build generates it. */
    private static Map<String, String> generated(List<ComponentContract> contracts) {
        Map<String, String> classNames = new LinkedHashMap<>();
        int index = 0;
        for (String path : TEMPLATES.keySet()) {
            classNames.put(path, "Page" + index++);
        }
        Map<String, CompiledCalls.Callee> callees = new LinkedHashMap<>();
        Map<String, ComponentContract> byPath = new LinkedHashMap<>();
        for (ComponentContract contract : contracts) {
            callees.put(contract.name(),
                    new CompiledCalls.Callee(contract, "gen." + classNames.get(contract.templatePath())));
            byPath.put(contract.templatePath(), contract);
        }
        Map<String, String> sources = new LinkedHashMap<>();
        TEMPLATES.forEach((path, html) -> sources.put(path, new CompiledProgramGenerator().generate(
                new RenderProgramCompiler(new ExpressionParser()).compile(new HtmlTemplateParser().parse(resource(path, html))),
                "gen", classNames.get(path), CompiledTypes.none(), new CompiledCalls(byPath.get(path), callees))));
        return sources;
    }

    private static List<CompiledTemplate> compile(Path directory, Map<String, String> sources) throws Exception {
        List<String> files = new ArrayList<>();
        List<String> names = new ArrayList<>();
        for (String source : sources.values()) {
            int start = source.indexOf("public final class ") + "public final class ".length();
            String name = source.substring(start, source.indexOf(' ', start));
            Path file = directory.resolve("gen/" + name + ".java");
            Files.createDirectories(file.getParent());
            Files.writeString(file, source);
            files.add(file.toString());
            names.add("gen." + name);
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

    private static <T> List<T> reversed(List<T> values) {
        List<T> result = new ArrayList<>(values);
        java.util.Collections.reverse(result);
        return result;
    }

    private static int count(String text, String part) {
        int count = 0;
        for (int index = text.indexOf(part); index >= 0; index = text.indexOf(part, index + 1)) {
            count++;
        }
        return count;
    }

    private static Map<String, String> templates() {
        Map<String, String> templates = new LinkedHashMap<>();
        templates.put("page.html", PAGE);
        templates.put("components/card.html", CARD);
        templates.put("components/badge.html", BADGE);
        templates.put("components/panel.html", PANEL);
        templates.put("components/list.html", LIST);
        return templates;
    }

    private static ParameterContract parameter(
            String name, String type, boolean required, ParameterContract.DefaultKind kind, String value) {
        return new ParameterContract(name, type, required, kind, Optional.ofNullable(value), Optional.empty());
    }

    private static ComponentContract contract(
            String name, String path, String html, List<ParameterContract> parameters, List<SlotContract> slots) {
        return new ComponentContract(name, "test." + name, path, resource(path, html).sha256(), parameters, slots, List.of());
    }

    private static SourceResource resource(String path, String content) {
        return SourceResource.of(path, content, ResourceOrigin.APPLICATION, null);
    }

    private static ComponentRegistry registry(List<ComponentContract> contracts, List<CompiledTemplate> compiled) {
        return new ComponentRegistry() {
            public RegistryVersion version() {
                return new RegistryVersion(1, 0);
            }

            public String moduleId() {
                return "test";
            }

            public List<ComponentContract> components() {
                return contracts;
            }

            public ModelAccessorRegistry accessors() {
                return type -> Optional.empty();
            }

            public List<String> templateResources() {
                return List.copyOf(TEMPLATES.keySet());
            }

            public List<CompiledTemplate> compiledTemplates() {
                return compiled;
            }
        };
    }
}
