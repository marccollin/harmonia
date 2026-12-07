package dev.harmonia.micronaut;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import java.util.Map;

public final class HarmoniaFragmentRenderer {
    private final TemplateEngine engine;

    public HarmoniaFragmentRenderer(TemplateEngine engine) {
        this.engine = engine;
    }

    public String render(String component, Map<String, ?> parameters, RenderContext context) {
        StringBuilder output = new StringBuilder();
        try {
            engine.renderComponent(component, parameters, Map.<String, SlotContent>of(), context, output);
        } catch (java.io.IOException exception) {
            throw new IllegalStateException("Unexpected failure writing a Harmonia fragment", exception);
        }
        return output.toString();
    }
}
