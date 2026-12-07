package dev.harmonia.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.forms.FormComponentRegistry;
import dev.harmonia.forms.model.FormAttributes;
import dev.harmonia.forms.model.ValidationMessage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class FormLibraryTest {
    @Test
    void renders_the_documented_accessible_form_with_the_form_registry() throws IOException {
        FormComponentRegistry registry = new FormComponentRegistry();
        Map<String, SourceResource> resources = new LinkedHashMap<>(RegistryTemplateLoader.load(registry, FormLibraryTest.class.getClassLoader()));
        resources.put("us5/accessible-form.html", SourceResource.of(
                "us5/accessible-form.html", resource("us5/accessible-form.html"), ResourceOrigin.APPLICATION, null));
        HarmoniaTemplateEngine engine = new HarmoniaTemplateEngine(
                resources, registry);

        assertEquals(resource("us5/accessible-form.golden.html"), engine.renderTemplate(
                "us5/accessible-form.html",
                RenderContext.strict(Map.of(
                        "email", "invalid",
                        "emailAttributes", new FormAttributes(
                                "Email address", "email", "", true, false, false, "email-error", true),
                        "emailErrors", List.of(new ValidationMessage("INVALID_EMAIL", "Enter a valid email address."))))));
    }

    @Test
    void registry_exposes_all_eight_form_component_contracts_and_templates() {
        FormComponentRegistry registry = new FormComponentRegistry();

        assertEquals(8, registry.components().size());
        assertTrue(registry.components().stream().allMatch(
                component -> registry.templateResources().contains(component.templatePath())));
    }

    private static String resource(String name) throws IOException {
        try (var stream = FormLibraryTest.class.getClassLoader().getResourceAsStream(name)) {
            return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
        }
    }
}
