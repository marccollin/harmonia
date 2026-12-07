package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderDiagnosticSink;
import dev.harmonia.api.render.UnresolvedValuePolicy;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.text.MessageFormat;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class MessageExpressionRenderingTest {
    private static final MessageResolver MESSAGES = (key, arguments, locale) -> {
        Map<String, String> values = locale.getLanguage().equals("fr")
                ? Map.of("title", "Bonjour", "welcome", "Bienvenue {0}, vous avez {1} messages")
                : Map.of("title", "Hello", "welcome", "Welcome {0}, you have {1} messages");
        String pattern = values.get(key);
        return pattern == null
                ? Optional.empty()
                : Optional.of(new MessageFormat(pattern, locale).format(arguments.toArray()));
    };

    @Test
    void renders_messages_in_text_attributes_and_directives_with_arguments() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<main title=\"#{title}\"><h1 comp:text=\"#{title}\"></h1>"
                        + "<p>#{welcome(${user.name}, ${count})}</p></main>"));

        assertEquals(
                "<main title=\"Bonjour\"><h1>Bonjour</h1><p>Bienvenue Camille, vous avez 3 messages</p></main>",
                engine.renderTemplate(
                        "page.html",
                        RenderContext.strict(Map.of("user", Map.of("name", "Camille"), "count", 3))
                                .withLocale(Locale.FRENCH)
                                .withMessageResolver(MESSAGES)));
    }

    @Test
    void selects_messages_using_the_render_context_locale() {
        HarmoniaTemplateEngine engine =
                HarmoniaTemplateEngine.fromStrings(Map.of("page.html", "<p>#{welcome('Ada', 2)}</p>"));

        assertEquals(
                "<p>Welcome Ada, you have 2 messages</p>",
                engine.renderTemplate(
                        "page.html",
                        RenderContext.strict(Map.of())
                                .withLocale(Locale.ENGLISH)
                                .withMessageResolver(MESSAGES)));
    }

    @Test
    void escapes_message_output_and_applies_the_unresolved_value_policy() {
        MessageResolver resolver = (key, arguments, locale) ->
                key.equals("markup") ? Optional.of("<strong>safe text</strong>") : Optional.empty();
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "page.html",
                "<p comp:text=\"#{markup}\"></p><p>#{missing.key}</p>"));
        RenderContext context = new RenderContext(
                Map.of(),
                Locale.ENGLISH,
                UnresolvedValuePolicy.ORIGINAL,
                RenderDiagnosticSink.NO_OP,
                resolver);

        assertEquals(
                "<p>&lt;strong&gt;safe text&lt;/strong&gt;</p><p>#{missing.key}</p>",
                engine.renderTemplate("page.html", context));
    }
}
