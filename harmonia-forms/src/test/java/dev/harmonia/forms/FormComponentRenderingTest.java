package dev.harmonia.forms;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.forms.model.FormAttributes;
import dev.harmonia.forms.model.FormOption;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class FormComponentRenderingTest {
    @Test
    void renders_text_textarea_and_file_controls_with_safe_attributes() throws IOException {
        FormAttributes attributes = new FormAttributes(
                "Email \"address\"", "email", "", true, false, false, "email-error", true);
        assertEquals(resource("forms/text-input.golden.html"), render("form-text-input", Map.of(
                "id", "email", "name", "email", "value", "a&b@example.test", "attributes", attributes)));
        assertEquals(resource("forms/textarea.golden.html"), render("form-textarea", Map.of(
                "id", "bio", "name", "bio", "value", "I <3 Harmonia", "attributes", FormAttributes.none())));
        assertEquals(resource("forms/file-input.golden.html"), render("form-file-input", Map.of(
                "id", "avatar", "name", "avatar",
                "attributes", new FormAttributes("", "", "image/png", false, false, false, "", false))));
    }

    @Test
    void renders_select_checkbox_and_radio_selection_state() throws IOException {
        List<FormOption> options = List.of(new FormOption("standard", "Standard"), new FormOption("express", "Express & quick"));
        assertEquals(resource("forms/select.golden.html"), render("form-select", Map.of(
                "id", "delivery", "name", "delivery", "selectedValue", "express", "options", options,
                "attributes", FormAttributes.none())));
        assertEquals(resource("forms/checkbox.golden.html"), render("form-checkbox", Map.of(
                "id", "terms", "name", "terms", "value", "accepted", "checked", true, "attributes", FormAttributes.none())));
        assertEquals(resource("forms/radio.golden.html"), render("form-radio", Map.of(
                "id", "contact-email", "name", "contact", "value", "email", "checked", false, "attributes", FormAttributes.none())));
    }

    @Test
    void renders_submit_button() throws IOException {
        assertEquals(resource("forms/submit-button.golden.html"), render("form-submit-button", Map.of(
                "label", "Save & continue", "attributes", new FormAttributes("", "", "", false, true, false, "", false))));
    }

    private static String render(String component, Map<String, ?> parameters) throws IOException {
        StringBuilder output = new StringBuilder();
        engine().renderComponent(component, parameters, Map.of(), RenderContext.strict(Map.of()), output);
        return output.toString();
    }

    private static HarmoniaTemplateEngine engine() {
        FormComponentRegistry registry = new FormComponentRegistry();
        return new HarmoniaTemplateEngine(RegistryTemplateLoader.load(registry, FormComponentRenderingTest.class.getClassLoader()), registry);
    }

    private static String resource(String name) throws IOException {
        try (var stream = FormComponentRenderingTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
