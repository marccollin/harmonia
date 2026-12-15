package dev.harmonia.micronaut;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.render.BufferedAppendable;
import dev.harmonia.api.registry.ComponentRegistry;
import io.micronaut.core.io.Writable;
import io.micronaut.http.HttpRequest;
import io.micronaut.views.ViewsRenderer;
import java.io.IOException;
import java.io.Writer;
import java.util.Map;

public final class HarmoniaViewRenderer implements ViewsRenderer<Map<String, ?>, HttpRequest<?>> {
    private final TemplateEngine engine;
    private final java.util.Set<String> templateResources;

    public HarmoniaViewRenderer(TemplateEngine engine, ComponentRegistry applicationRegistry) {
        this.engine = engine;
        templateResources = java.util.Set.copyOf(applicationRegistry.templateResources());
    }

    @Override
    public Writable render(String viewName, Map<String, ?> data, HttpRequest<?> request) {
        return new HarmoniaWritable(viewName, data == null ? Map.of() : data);
    }

    @Override
    public boolean exists(String viewName) {
        return templateResources.contains(viewName);
    }

    private final class HarmoniaWritable implements Writable {
        private final String viewName;
        private final Map<String, Object> values;

        private HarmoniaWritable(String viewName, Map<String, ?> values) {
            this.viewName = viewName;
            this.values = new java.util.LinkedHashMap<>(values);
        }

        @Override
        public void writeTo(Writer writer) throws IOException {
            BufferedAppendable output = new BufferedAppendable(writer);
            try {
                engine.renderTemplate(viewName, RenderContext.strict(values), output);
            } finally {
                output.flush();
            }
        }
    }
}
