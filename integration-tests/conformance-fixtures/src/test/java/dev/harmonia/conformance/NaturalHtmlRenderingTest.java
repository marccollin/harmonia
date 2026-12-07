package dev.harmonia.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class NaturalHtmlRenderingTest {
    @Test
    void renders_component_free_natural_html_fixture() throws IOException {
        String template = resource("us1/natural-html.html");
        assertEquals(
                resource("us1/natural-html.golden.html"),
                HarmoniaTemplateEngine.fromStrings(Map.of("us1/natural-html.html", template))
                        .renderTemplate(
                                "us1/natural-html.html",
                                RenderContext.strict(Map.of(
                                        "title", "Harmonia & Co",
                                        "enabled", true,
                                        "message", "Hello",
                                        "names", List.of("Ada", "Lin"),
                                        "url", "/people?q=a&b",
                                        "trusted", "<strong>trusted</strong>"))));
    }

    private static String resource(String name) throws IOException {
        try (var stream = NaturalHtmlRenderingTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
