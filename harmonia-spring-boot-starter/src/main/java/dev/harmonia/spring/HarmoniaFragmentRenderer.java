package dev.harmonia.spring;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import java.util.Map;
import java.util.Objects;

public final class HarmoniaFragmentRenderer {
    private final TemplateEngine engine;

    public HarmoniaFragmentRenderer(TemplateEngine engine) {
        this.engine = Objects.requireNonNull(engine, "engine");
    }

    public String render(String component, Map<String, ?> parameters, RenderContext context) {
        StringBuilder result = new StringBuilder();
        try {
            engine.renderComponent(component, parameters, Map.<String, SlotContent>of(), context, result);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Unexpected failure writing a Harmonia fragment", exception);
        }
        return result.toString();
    }
}
