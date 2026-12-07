package dev.harmonia.core.parser.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import org.junit.jupiter.api.Test;

final class HtmlTemplateParserTest {
    @Test
    void retains_natural_markup_and_source_locations() {
        var resource = SourceResource.of("parser.html", "<!doctype html>\n<!-- x --><p title='v'>text</p>", ResourceOrigin.APPLICATION, null);
        var template = new HtmlTemplateParser().parse(resource);

        assertEquals(4, template.nodes().size());
        assertEquals(2, template.nodes().get(3).span().startLine());
    }

    @Test
    void rejects_mismatched_and_self_closing_harmonia_elements() {
        HtmlTemplateParser parser = new HtmlTemplateParser();
        assertThrows(
                TemplateParseException.class,
                () -> parser.parse(SourceResource.of("bad.html", "<p></main>", ResourceOrigin.APPLICATION, null)));
        assertThrows(
                TemplateParseException.class,
                () -> parser.parse(SourceResource.of("bad.html", "<comp:card />", ResourceOrigin.APPLICATION, null)));
    }
}
