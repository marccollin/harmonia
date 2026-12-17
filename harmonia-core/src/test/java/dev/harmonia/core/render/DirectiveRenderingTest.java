package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class DirectiveRenderingTest {
    @Test
    void raw_subtrees_do_not_parse_literal_expressions_during_preparation() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<code COMP:RAW=\"${raw}\">${threshold &lt; score}"
                        + "<span title=\"${not an expression}\">#{invalid message syntax}</span></code>"));

        assertEquals(
                "<code>${threshold &lt; score}"
                        + "<span title=\"${not an expression}\">#{invalid message syntax}</span></code>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("raw", true))));
    }

    @Test
    void false_raw_directive_still_evaluates_child_expressions() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<code comp:raw=\"${raw}\"><span comp:text=\"${name}\">${name}</span></code>"));

        assertEquals(
                "<code><span>Ada &amp; Grace</span></code>",
                engine.renderTemplate(
                        "page.html", RenderContext.strict(Map.of("raw", false, "name", "Ada & Grace"))));
    }

    @Test
    void renders_every_v1_directive_and_iteration_state() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<section comp:with=\"greeting=${'hi'}\"><p comp:text=\"${greeting}\"></p>"
                        + "<i comp:if=\"${show}\">yes</i><i comp:unless=\"${show}\">no</i>"
                        + "<ul><li comp:each=\"item : ${items}\" comp:attr-data-i=\"${itemState.index}\""
                        + " comp:class-odd=\"${itemState.odd}\">${item}</li></ul>"
                        + "<a comp:attr-title=\"${title}\" comp:class-active=\"${show}\"></a>"
                        + "<code comp:raw=\"true\">${title}</code></section>"));

        assertEquals(
                "<section><p>hi</p><i>yes</i><ul><li data-i=\"0\">a</li><li data-i=\"1\" class=\"odd\">b</li></ul>"
                        + "<a title=\"T\" class=\"active\"></a><code>${title}</code></section>",
                engine.renderTemplate(
                        "page.html",
                        RenderContext.strict(Map.of("show", true, "items", List.of("a", "b"), "title", "T"))));
    }

    @Test
    void prepared_iteration_handles_case_insensitive_directive_names() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<ul><li COMP:EACH=\"item : ${items}\" COMP:ATTR-data-i=\"${itemState.index}\">${item}</li></ul>"));

        assertEquals(
                "<ul><li data-i=\"0\">a</li><li data-i=\"1\">b</li></ul>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("items", List.of("a", "b")))));
    }

    @Test
    void comparisonsWithLessThanWorkInTextAndAttributes() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html", "<p>${a<b}|${b < a}</p><p comp:text=\"${a<b}\"></p>"));

        assertEquals(
                "<p>true|false</p><p>true</p>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("a", 2, "b", 5))));
    }
}
