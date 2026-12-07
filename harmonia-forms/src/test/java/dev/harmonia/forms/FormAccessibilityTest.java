package dev.harmonia.forms;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.forms.model.FormAttributes;
import dev.harmonia.forms.model.ValidationMessage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class FormAccessibilityTest {
    @Test
    void renders_visible_validation_messages_in_an_alert() throws IOException {
        String rendered = render("form-error", Map.of(
                "id", "email-error", "messages", List.of(new ValidationMessage("INVALID_EMAIL", "Enter a valid email address."))));

        assertEquals(resource("forms/error-display.golden.html"), rendered);
    }

    @Test
    void associates_invalid_controls_with_their_error_display() throws IOException {
        String control = render("form-text-input", Map.of(
                "id", "email", "name", "email", "value", "",
                "attributes", new FormAttributes("", "email", "", true, false, false, "email-error", true)));
        String errors = render("form-error", Map.of(
                "id", "email-error", "messages", List.of(new ValidationMessage("REQUIRED", "Email is required."))));

        assertTrue(control.contains("aria-describedby=\"email-error\""));
        assertTrue(control.contains("aria-invalid=\"true\""));
        assertTrue(errors.contains("id=\"email-error\""));
    }

    @Test
    void omits_the_error_display_when_there_are_no_messages() throws IOException {
        assertEquals("\n", render("form-error", Map.of("id", "email-error", "messages", List.of())));
    }

    private static String render(String component, Map<String, ?> parameters) throws IOException {
        StringBuilder output = new StringBuilder();
        engine().renderComponent(component, parameters, Map.of(), RenderContext.strict(Map.of()), output);
        return output.toString();
    }

    private static HarmoniaTemplateEngine engine() {
        FormComponentRegistry registry = new FormComponentRegistry();
        return new HarmoniaTemplateEngine(RegistryTemplateLoader.load(registry, FormAccessibilityTest.class.getClassLoader()), registry);
    }

    private static String resource(String name) throws IOException {
        try (var stream = FormAccessibilityTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
