package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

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

    @Test
    void iterating_a_map_exposes_key_and_value_of_each_entry() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<i comp:each=\"e, st : ${prices}\">${st.index}:${e.key}=${e.value};</i>"));

        assertEquals(
                "<i>0:a=1;</i><i>1:b=2;</i>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of(
                        "prices", new java.util.LinkedHashMap<>(java.util.Map.of("a", 1)) {
                            {
                                put("b", 2);
                            }
                        }))));
    }

    @Test
    void map_values_iterates_the_values_of_a_map() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html", "<i comp:each=\"v : ${prices.values()}\">${v};</i>${prices.values().size()}"
                        + "<b comp:if=\"${prices.containsKey('a')}\">has</b><b comp:if=\"${prices.containsKey('z')}\">no</b>"
                        + "<u comp:if=\"${prices.containsValue(7)}\">v7</u><u comp:if=\"${prices.containsValue(8)}\">v8</u>"));

        assertEquals(
                "<i>7;</i>1<b>has</b><u>v7</u>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("prices", Map.of("a", 7)))));
    }

    @Test
    void map_key_set_get_and_is_empty_render() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html", "<i comp:each=\"k : ${prices.keySet()}\">${k};</i>${prices.get('a')}${prices.get(1)}"
                        + "<b comp:if=\"${prices.isEmpty()}\">e</b><b comp:if=\"${not prices.isEmpty()}\">n</b>"));

        assertEquals(
                "<i>a;</i>7<b>n</b>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("prices", Map.of("a", 7)))));
    }

    @Test
    void map_index_matches_numeric_keys_across_types() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html", "${names[1]}"));

        assertEquals(
                "one",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("names", Map.of(1, "one")))));
        assertThrows(
                RuntimeException.class,
                () -> HarmoniaTemplateEngine.fromStrings(Map.of("page.html", "${names[9]}"))
                        .renderTemplate("page.html", RenderContext.strict(Map.of("names", Map.of(1, "one")))));
    }

    @Test
    void arrays_of_primitives_and_objects_are_iterated_and_indexed() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html", "<i comp:each=\"n : ${grades}\">${n};</i>${grades[1]}"
                        + "<u comp:if=\"${none}\">e</u><u comp:unless=\"${none}\">n</u>"
                        + "<s comp:each=\"w : ${words}\">${w}</s>"));

        assertEquals(
                "<i>10;</i><i>20;</i>20<u>n</u><s>a</s><s>b</s>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of(
                        "grades", new int[] {10, 20}, "none", new int[0], "words", new String[] {"a", "b"}))));
        assertThrows(
                RuntimeException.class,
                () -> HarmoniaTemplateEngine.fromStrings(Map.of("page.html", "${grades[3]}"))
                        .renderTemplate("page.html", RenderContext.strict(Map.of("grades", new int[] {10, 20}))));
    }

    @Test
    void list_contains_and_is_empty_render() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html", "<b comp:if=\"${nums.contains(2)}\">has</b><b comp:if=\"${nums.contains(9)}\">no</b>"
                        + "<i comp:if=\"${nums.isEmpty()}\">e</i><i comp:if=\"${not nums.isEmpty()}\">n</i>"
                        + "<u comp:if=\"${names.contains('a')}\">a</u>"));

        assertEquals(
                "<b>has</b><i>n</i><u>a</u>",
                engine.renderTemplate(
                        "page.html", RenderContext.strict(Map.of("nums", java.util.List.of(1, 2), "names", java.util.List.of("a")))));
    }

    @Test
    void renders_nested_generic_collections() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<i comp:each=\"e : ${groups}\">${e.key}:<b comp:each=\"n : ${e.value}\">${n}</b></i>"
                        + "${groups.get('a')[1]}${groups.b.size()}"));

        assertEquals(
                "<i>a:<b>1</b><b>2</b></i><i>b:<b>3</b></i>21",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of(
                        "groups", new java.util.TreeMap<>(Map.of("a", List.of(1, 2), "b", List.of(3)))))));
    }
}
