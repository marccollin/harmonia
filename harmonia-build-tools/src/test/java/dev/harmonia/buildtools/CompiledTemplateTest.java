package dev.harmonia.buildtools;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.CompiledTemplate;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderDiagnosticSink;
import dev.harmonia.api.render.UnresolvedValuePolicy;
import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.render.CompiledProgramGenerator;
import dev.harmonia.core.render.program.RenderProgramCompiler;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import javax.tools.JavaCompiler;
import javax.tools.ToolProvider;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class CompiledTemplateTest {
    private static final String PAGE = """
            <!DOCTYPE html>
            <html><head><title comp:text="${title}">t</title><!-- note --></head>
            <body class="page wide" data-x='1'>
            <h1 id="main" comp:utext="${raw}">x</h1>
            <ul>
            <li comp:each="item, st : ${items}" class="row" comp:class-odd="${st.odd}" comp:class-big="${item.size > 3}"
                comp:attr-data-n="${item.name}" title="Item ${st.count}: ${item.name}">
              <span comp:if="${st.first}">first</span><span comp:unless="${st.first}">next</span>
              <a href="/items/${item.name}" comp:attr-hidden="${item.hidden}">${item.name} &amp; co</a>
              <br><input type="text" value="${item.name}" disabled>
            </li>
            </ul>
            <p comp:if="${missing}">never</p>
            <div comp:with="x=${title}"><b>${x}</b></div>
            <pre comp:raw="true"><i>${untouched}</i></pre>
            <comp:block comp:each="item, st : ${items}"><comp:block comp:if="${st.first}">[first]</comp:block><comp:block comp:unless="${st.first}"><i>${item.name}</i></comp:block>;</comp:block>
            <comp:block comp:with="y=${title}">(${y})</comp:block>
            <p comp:with="title=${title}, t2=${title}, title=${raw}">${title}/${t2}</p>
            <section comp:each="item : ${items}" comp:with="item=${item.name}, extra=${title}" comp:if="${item}">${item}[${extra}]<comp:block comp:with="item=${title}">${item}</comp:block>${item}</section>
            <section comp:with="label=${item.name}, extra=${title}" comp:each="item : ${items}">${label}[${extra}]</section>
            <comp:block comp:with="prefix=${title}"><p comp:each="item : ${items}" comp:with="tag=${prefix + item.name}">${tag}</p>${prefix}</comp:block>
            <comp:block comp:with="a=${title}"><comp:block comp:with="b=${a}, a=${raw}">${a}${b}</comp:block>${a}</comp:block>
            <comp:block comp:with="a=${title}"><p comp:with="a=${raw}, b=${a}, c=${a + b}, a=${b}">${a}|${b}|${c}</p></comp:block>
            <p comp:with="p=${title + ', ' + title}, q=${'a,b'}, r=${title}">${p}|${q}|${r}</p>
            <comp:block comp:switch="${true}"><u comp:case="${missing}">no</u><u comp:case="*">default</u></comp:block>
            <section comp:each="item, st : ${items}" comp:switch="${item.size}">text<p comp:case="*">other ${st.count}</p><p comp:case="${2}">two</p><p comp:case="${4}" comp:if="${st.last}">four</p><p comp:case="${5}" comp:each="n : ${items}">five ${n.name}</p>tail</section>
            <comp:block comp:each="item : ${items}"><comp:block comp:switch="${item.name}"><b comp:case="${'ab'}">ab!</b><comp:block comp:case="${'<xyz>'}"><i>${item.size}</i></comp:block></comp:block>.</comp:block>
            <p comp:each="e, st : ${scores}">${st.index}:${e.key}=${e.value}</p>
            <p comp:each="v : ${scores.values()}" comp:if="${scores.values().size() == 1 and scores.containsKey('ann') and (not scores.containsKey('zed')) and scores.containsValue(3) and (not scores.containsValue(4))}">v${v}</p>
            <p comp:each="k : ${scores.keySet()}" comp:if="${scores.get('ann') == 3 and scores.get(3) == null and (not scores.isEmpty())}">k${k}${scores.get('ann')}</p>
            <p comp:if="${emptyScores.isEmpty() and (not scores.isEmpty())}">empty</p>
            <p comp:if="${items.isEmpty() == false and tagList.contains('x') and (not tagList.contains('y')) and tagList.contains(2) and emptyTags.isEmpty()}">list</p>
            <p comp:each="n, st : ${grades}">${st.index}=${n}/${grades[st.index]}</p><i comp:if="${grades[1] == 20}">idx</i><b comp:if="${noGrades}">no</b><b comp:unless="${noGrades}">none</b><u comp:each="w : ${words}">${w}</u>
            <p comp:class-a="${true}" comp:class-b="${false}">tail</p>
            </body></html>
            """;

    @Test
    void generatedRendererMatchesInterpreterByteForByte(@TempDir Path directory) throws Exception {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("title", "A <b> & \"c\"");
        variables.put("raw", "<em>raw</em>");
        variables.put("missing", false);
        variables.put("untouched", "u");
        variables.put("scores", new LinkedHashMap<>(Map.of("ann", 3)));
        variables.put("grades", new int[] {10, 20, 30});
        variables.put("noGrades", new int[0]);
        variables.put("words", new String[] {"a", "b"});
        variables.put("tagList", List.of("x", 2));
        variables.put("emptyTags", List.of());
        variables.put("emptyScores", new LinkedHashMap<String, Integer>());
        variables.put("items", List.of(
                Map.of("name", "ab", "size", 2, "hidden", false),
                Map.of("name", "<xyz>", "size", 5, "hidden", true),
                Map.of("name", "q\"r", "size", 4, "hidden", "yes")));
        Map<String, SourceResource> resources = Map.of("page.html", resource(PAGE));

        HarmoniaTemplateEngine interpreted = new HarmoniaTemplateEngine(resources, registry(List.of()), false);
        List<CompiledTemplate> compiled = compile(directory, resources.get("page.html"));
        HarmoniaTemplateEngine generated = new HarmoniaTemplateEngine(resources, registry(compiled), true);

        String expected = interpreted.renderTemplate("page.html", RenderContext.strict(variables));
        assertTrue(expected.contains("class=\"row odd big\"") || expected.contains("class=\"row big\""), expected);
        assertTrue(expected.contains("<p>two</p>") && expected.contains("<p>four</p>") && expected.contains("<b>ab!</b>"), expected);
        assertTrue(expected.contains("<p>0:ann=3</p>") && expected.contains("<p>v3</p>")
                        && expected.contains("<p>kann3</p>") && expected.contains("<p>empty</p>") && expected.contains("<p>list</p>"), expected);
        assertTrue(expected.contains("[first];<i>&lt;xyz&gt;</i>;") && !expected.contains("comp:block"), expected);
        assertEquals(expected, generated.renderTemplate("page.html", RenderContext.strict(variables)));
    }

    @Test
    void staleRendererIsIgnoredAndTheTemplateIsInterpreted(@TempDir Path directory) throws Exception {
        SourceResource original = resource("<p comp:text=\"${v}\">old</p>");
        List<CompiledTemplate> compiled = compile(directory, original);
        SourceResource edited = resource("<p comp:text=\"${v}\">new</p><i>edited</i>");

        HarmoniaTemplateEngine engine =
                new HarmoniaTemplateEngine(Map.of("page.html", edited), registry(compiled), true);

        assertEquals("<p>x</p><i>edited</i>", engine.renderTemplate("page.html", RenderContext.strict(Map.of("v", "x"))));
        assertNotEquals(original.sha256(), edited.sha256());
    }

    @Test
    void fastPathMatchesInterpreterForNullsAndUnresolvedValuesUnderEveryPolicy(@TempDir Path directory)
            throws Exception {
        SourceResource page = resource("""
                <p comp:text="${a + b}">1</p><p comp:text="${missing}">2</p><p comp:text="${n.x}">3</p>
                <p comp:text="${n ?: 'dflt'}">4</p><p comp:text="${a > 1 ? 'big' : 'small'}">5</p>
                <p comp:if="${a > 1 and b < 5 or missing}">6</p><p comp:unless="${n}">7</p>
                <p comp:text="${-a}">8</p><p comp:text="${a == 2 ? s : not b}">9</p>
                <i comp:each="v : ${list}" comp:text="${v.q ?: v}">10</i><b>${missing} ${a + 1} ${n.x}</b>
                <u title="a ${missing} b ${s}" comp:attr-data-x="${n.x}" comp:class-k="${missing}">11</u>
                """);
        Map<String, SourceResource> resources = Map.of("page.html", page);
        List<CompiledTemplate> compiled = compile(directory, page);
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("a", 2);
        variables.put("b", 3);
        variables.put("s", "str");
        variables.put("n", null);
        variables.put("list", List.of(Map.of("q", "x"), Map.of("z", 1), "plain"));
        for (UnresolvedValuePolicy policy : UnresolvedValuePolicy.values()) {
            RenderContext context = new RenderContext(
                    variables, Locale.ROOT, policy, RenderDiagnosticSink.NO_OP, MessageResolver.NONE);
            String expected = outcome(new HarmoniaTemplateEngine(resources, registry(List.of()), false), context);
            String actual = outcome(new HarmoniaTemplateEngine(resources, registry(compiled), true), context);
            assertEquals(expected, actual, policy.name());
        }
    }

    @Test
    void loopStateIsCreatedOnlyWhenACompiledExpressionReadsIt(@TempDir Path directory) throws Exception {
        String unused = "<li comp:each=\"v : ${list}\" comp:text=\"${v}\">x</li>";
        String compiledRead = "<li comp:each=\"v, st : ${list}\" comp:text=\"${st.count}\">x</li>";
        assertTrue(!generated(unused).contains("rt.state("), generated(unused));
        assertTrue(generated(compiledRead).contains("rt.state("), generated(compiledRead));

        SourceResource page = resource("""
                <li comp:each="v, st : ${list}">${list[st.index]}|${st.count}</li>
                <p comp:each="v : ${list}">${list[vState.index]}${vState.last}</p>
                <ul comp:each="o, os : ${list}"><li comp:each="i : ${list}">${os.index}${list[os.index]}${iState.first}</li></ul>
                <b comp:each="v, st : ${list}">${v}</b><i comp:each="v : ${list}">${v}</i>
                """);
        Map<String, SourceResource> resources = Map.of("page.html", page);
        List<CompiledTemplate> compiled = compile(directory, page);
        for (List<String> list : List.of(List.<String>of(), List.of("a"), List.of("a", "<b>", "c"))) {
            RenderContext context = RenderContext.strict(Map.of("list", list));
            assertEquals(
                    new HarmoniaTemplateEngine(resources, registry(List.of()), false).renderTemplate("page.html", context),
                    new HarmoniaTemplateEngine(resources, registry(compiled), true).renderTemplate("page.html", context));
        }
    }

    @Test
    void largeTemplatesAreSplitIntoSmallMethodsAndStillMatchTheInterpreter(@TempDir Path directory) throws Exception {
        String html = "<ul comp:each=\"v, st : ${list}\" class=\"o\">" + rows(1500)
                + "<li comp:text=\"${st.count}\">n</li></ul>";
        SourceResource page = resource(html);
        Map<String, SourceResource> resources = Map.of("page.html", page);
        Map<String, Object> variables = Map.of("x", 700, "list", List.of(Map.of("name", "<a>"), Map.of("name", "b")));
        RenderContext context = RenderContext.strict(variables);

        List<CompiledTemplate> compiled = compile(directory, page);

        assertEquals(
                new HarmoniaTemplateEngine(resources, registry(List.of()), false).renderTemplate("page.html", context),
                new HarmoniaTemplateEngine(resources, registry(compiled), true).renderTemplate("page.html", context));
    }

    @Test
    void switchesTooLargeForOneMethodStayInterpretedAndMatch(@TempDir Path directory) throws Exception {
        StringBuilder html = new StringBuilder("<div comp:switch=\"${x}\">");
        for (int index = 0; index < 400; index++) {
            html.append("<p comp:case=\"${").append(index).append("}\">case ").append(index).append("</p>");
        }
        html.append("<p comp:case=\"*\">other</p></div>");
        SourceResource page = resource(html.toString());
        Map<String, SourceResource> resources = Map.of("page.html", page);
        List<CompiledTemplate> compiled = compile(directory, page);

        for (int x : new int[] {0, 399, 1000}) {
            RenderContext context = RenderContext.strict(Map.of("x", x));
            String expected = new HarmoniaTemplateEngine(resources, registry(List.of()), false)
                    .renderTemplate("page.html", context);
            assertEquals(expected, new HarmoniaTemplateEngine(resources, registry(compiled), true)
                    .renderTemplate("page.html", context));
        }
    }

    private static String rows(int count) {
        StringBuilder html = new StringBuilder("<div>");
        for (int row = 0; row < count; row++) {
            html.append("<p class=\"c\" comp:if=\"${x > ").append(row)
                    .append("}\" comp:attr-data-a=\"${v.name}\" title=\"t ${v.name}\">row ").append(row)
                    .append(" ${v.name} <b comp:text=\"${v.name + 'k'}\">x</b></p>\n");
        }
        return html.append("</div>").toString();
    }

    private static String generated(String html) {
        return new CompiledProgramGenerator().generate(
                new RenderProgramCompiler(new ExpressionParser()).compile(new HtmlTemplateParser().parse(resource(html))),
                "gen", "Page");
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

    private static List<CompiledTemplate> compile(Path directory, SourceResource resource) throws Exception {
        Template template = new HtmlTemplateParser().parse(resource);
        String source = new CompiledProgramGenerator().generate(
                new RenderProgramCompiler(new ExpressionParser()).compile(template), "gen", "Page");
        Path file = directory.resolve("gen/Page.java");
        Files.createDirectories(file.getParent());
        Files.writeString(file, source);
        JavaCompiler compiler = ToolProvider.getSystemJavaCompiler();
        String classpath = System.getProperty("java.class.path");
        int status = compiler.run(null, null, null, "-cp", classpath, "-d", directory.toString(), file.toString());
        assertEquals(0, status, source);
        URLClassLoader loader = new URLClassLoader(new URL[] {directory.toUri().toURL()},
                CompiledTemplateTest.class.getClassLoader());
        List<CompiledTemplate> result = new ArrayList<>();
        result.add((CompiledTemplate) loader.loadClass("gen.Page").getDeclaredConstructor().newInstance());
        return result;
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
                return type -> java.util.Optional.empty();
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
