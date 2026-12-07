package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class EscapingTest {
    @Test
    void escapes_text_attributes_and_urls_but_not_trusted_unescaped_text() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<a title=\"${value}\" href=\"@{url}\"><span comp:text=\"${value}\"></span>"
                        + "<b comp:utext=\"${trusted}\"></b></a>"));

        assertEquals(
                "<a title=\"&quot;&amp;&lt;&gt;\" href=\"/search?q=a&amp;b=&lt;x&gt;\"><span>\"&amp;&lt;&gt;</span><b><em>ok</em></b></a>",
                engine.renderTemplate(
                        "page.html",
                        RenderContext.strict(Map.of(
                                "value", "\"&<>",
                                "url", "/search?q=a&b=<x>",
                                "trusted", "<em>ok</em>"))));
    }

    @Test
    void rejects_dangerous_url_schemes_without_treating_them_as_trusted_markup() {
        HarmoniaTemplateEngine engine =
                HarmoniaTemplateEngine.fromStrings(Map.of("page.html", "<a href=\"@{url}\">safe</a>"));

        assertEquals(
                "<a href=\"#\">safe</a>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of("url", "javascript:alert(1)"))));
    }
}
