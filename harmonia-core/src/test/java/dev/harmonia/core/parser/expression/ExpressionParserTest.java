package dev.harmonia.core.parser.expression;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.source.SourceSpan;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ExpressionParserTest {
    @Test
    void reuses_parsed_expression_for_the_same_source_and_span() {
        ExpressionParser parser = new ExpressionParser();
        SourceSpan span = new SourceSpan("expressions.html", 0, 17, 1, 1, 1, 18);

        var first = parser.parse("${order.customer}", span);

        assertSame(first, parser.parse("${order.customer}", span));
        assertNotSame(first, parser.parse("${order.customer}", new SourceSpan("expressions.html", 1, 18, 1, 2, 1, 19)));
    }

    @Test
    void parses_and_evaluates_v1_precedence_postfix_and_literals() {
        SourceResource resource = SourceResource.of("expressions.html", "", ResourceOrigin.APPLICATION, null);
        SourceSpan span = new SourceSpan(resource.logicalPath(), 0, 0, 1, 1, 1, 1);
        new ExpressionParser().parse("not false and (items[0].name + '-' + 2) == 'a-2' ? 'yes' : value ?: 'none'", span);
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<p>${items[0].name + '-' + 2 == 'a-2' and not false ? value ?: 'none' : 'bad'}</p>"));

        assertEquals(
                "<p>yes</p>",
                engine.renderTemplate(
                        "page.html",
                        RenderContext.strict(Map.of("items", List.of(Map.of("name", "a")), "value", "yes"))));
    }
}
