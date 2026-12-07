package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.parser.html.TemplateParseException;
import java.util.AbstractMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;

final class SwitchRenderingTest {
    @Test
    void evaluates_selector_once_even_when_multiple_cases_are_checked() {
        AtomicInteger reads = new AtomicInteger();
        Map<String, Object> model = new AbstractMap<>() {
            @Override
            public Set<Entry<String, Object>> entrySet() {
                return Set.of(Map.entry("status", "ready"));
            }

            @Override
            public Object get(Object key) {
                reads.incrementAndGet();
                return "ready";
            }
        };

        assertEquals("<div><i>ready</i></div>", render(
                "<div comp:switch=\"${model.status}\"><i comp:case=\"'pending'\">pending</i>"
                        + "<i comp:case=\"'ready'\">ready</i><i comp:case=\"*\">default</i></div>",
                Map.of("model", model)));
        assertEquals(1, reads.get());
    }

    @Test
    void selects_first_match_and_skips_later_case_expressions_and_unselected_content() {
        String source = "<section comp:switch=\"${status}\"><header>State</header>"
                + "<i comp:case=\"*\">fallback ${missing}</i>"
                + "<b comp:case=\"${'ready'}\">ready</b>"
                + "<b comp:case=\"${'ready'}\">duplicate ${missing}</b>"
                + "<b comp:case=\"${missing}\">unreachable</b></section>";

        assertEquals("<section><header>State</header><b>ready</b></section>",
                render(source, Map.of("status", "ready")));
    }

    @Test
    void renders_default_only_when_no_case_matches_and_preserves_ordinary_children() {
        assertEquals("<div><i>default</i>text<hr></div>", render(
                "<div comp:switch=\"${status}\"><i comp:case=\"*\">default</i>text"
                        + "<i comp:case=\"'ready'\">ready</i><hr></div>", Map.of("status", "other")));
        assertEquals("<div>text</div>", render(
                "<div comp:switch=\"false\">text<i comp:case=\"true\">yes</i></div>", Map.of()));
    }

    @Test
    void shares_expression_equality_for_numbers_null_booleans_and_literal_star() {
        assertEquals("<div><i>number</i></div>", render(
                "<div comp:switch=\"${number}\"><i comp:case=\"1.0\">number</i></div>",
                Map.of("number", 1L)));
        assertEquals("<div><i>null</i></div>", render(
                "<div comp:switch=\"null\"><i comp:case=\"null\">null</i></div>", Map.of()));
        assertEquals("<div><i>false</i></div>", render(
                "<div comp:switch=\"false\"><i comp:case=\"false\">false</i></div>", Map.of()));
        assertEquals("<div><i>star</i></div>", render(
                "<div comp:switch=\"'*'\"><i comp:case=\"'*'\">star</i>"
                        + "<i comp:case=\"*\">default</i></div>", Map.of()));
    }

    @Test
    void nests_switches_and_uses_each_and_with_scopes() {
        String source = "<div comp:each=\"item : ${items}\" comp:with=\"selected=${item}\""
                + " comp:switch=\"${selected}\"><section comp:case=\"1\" comp:switch=\"${inner}\">"
                + "<b comp:case=\"true\" comp:text=\"${selected}\"></b>"
                + "<b comp:case=\"*\">inner default</b></section>"
                + "<i comp:case=\"*\">outer default</i></div>";

        assertEquals("<div><section><b>1</b></section></div><div><i>outer default</i></div>",
                render(source, Map.of("items", List.of(1, 2), "inner", true)));
    }

    @Test
    void applies_conditions_and_content_directives_after_selection() {
        assertEquals("<div></div>", render(
                "<div comp:switch=\"1\"><i comp:case=\"1\" comp:if=\"false\">hidden</i>"
                        + "<i comp:case=\"*\">default</i></div>", Map.of()));
        assertEquals("<div><i>&lt;ready&gt;</i></div>", render(
                "<div comp:switch=\"1\"><i comp:case=\"1\" comp:text=\"${text}\"></i></div>",
                Map.of("text", "<ready>")));
        assertEquals("", render(
                "<div comp:switch=\"${missing}\" comp:if=\"false\"><i comp:case=\"*\">default</i></div>",
                Map.of()));
    }

    @Test
    void rejects_orphan_cases_duplicate_defaults_and_switches_without_processed_children() {
        for (String source : List.of(
                "<i comp:case=\"1\">orphan</i>",
                "<div comp:switch=\"1\"><section><i comp:case=\"1\">nested orphan</i></section></div>",
                "<div comp:switch=\"1\"><i comp:case=\"*\"></i><i COMP:CASE=\" * \"></i></div>",
                "<input comp:switch=\"1\">",
                "<comp:card comp:switch=\"1\"></comp:card>",
                "<comp:slot name=\"body\" comp:switch=\"1\"></comp:slot>",
                "<div comp:switch=\"1\" comp:text=\"'text'\"></div>",
                "<div comp:switch=\"1\" comp:utext=\"'text'\"></div>",
                "<div comp:switch=\"1\" comp:raw=\"true\"></div>",
                "<div comp:switch=\"1\" COMP:SWITCH=\"2\"></div>")) {
            TemplateParseException exception = assertThrows(TemplateParseException.class,
                    () -> HarmoniaTemplateEngine.fromStrings(Map.of("page.html", source)), source);
            assertEquals(DiagnosticCode.TEMPLATE_SYNTAX, exception.code());
            assertEquals("page.html", exception.span().resourcePath());
        }
    }

    private static String render(String source, Map<String, Object> variables) {
        return HarmoniaTemplateEngine.fromStrings(Map.of("page.html", source))
                .renderTemplate("page.html", RenderContext.strict(variables));
    }
}
