package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class IsolatedComponentRenderingTest {
    @Test
    void isolated_component_uses_the_same_rendering_pipeline() {
        ComponentContract component = new ComponentContract("message", "example.Message", "message.html", "d",
                List.of(), List.of(), List.of());
        ComponentRegistry registry = new ComponentRegistry() {
            @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
            @Override public String moduleId() { return "test:components"; }
            @Override public List<ComponentContract> components() { return List.of(component); }
            @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
            @Override public List<String> templateResources() { return List.of("message.html", "page.html"); }
        };
        HarmoniaTemplateEngine engine = new HarmoniaTemplateEngine(Map.of(
                "message.html", SourceResource.of("message.html", "<p>hello</p>", ResourceOrigin.APPLICATION, null),
                "page.html", SourceResource.of("page.html", "<comp:message></comp:message>", ResourceOrigin.APPLICATION, null)), registry);
        assertEquals(engine.renderTemplate("page.html", RenderContext.strict(Map.of())),
                render(engine));
    }

    private static String render(HarmoniaTemplateEngine engine) {
        StringBuilder output = new StringBuilder();
        try {
            engine.renderComponent("message", Map.of(), Map.of(), RenderContext.strict(Map.of()), output);
        } catch (java.io.IOException exception) {
            throw new AssertionError(exception);
        }
        return output.toString();
    }
}
