package dev.harmonia.quarkus.runtime;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.DevelopmentTemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;

/**
 * Development mode: an edited template shows on the next request without a restart.
 *
 * @see DevelopmentTemplateEngine
 */
public final class HarmoniaDevMode implements TemplateEngine {
    private final DevelopmentTemplateEngine engine;

    public HarmoniaDevMode(ComponentRegistry registry, ClassLoader classLoader) {
        this(registry, classLoader, List.of());
    }

    /**
     * @param sourceRoots directories searched, in order, before the class path, for each template path the
     *                    registry declares; relative paths are resolved against the working directory
     */
    public HarmoniaDevMode(ComponentRegistry registry, ClassLoader classLoader, List<Path> sourceRoots) {
        this.engine = new DevelopmentTemplateEngine(registry, classLoader, sourceRoots);
    }

    /**
     * The engine for the templates as they are now.
     *
     * @throws IllegalStateException if a declared template is missing or cannot be read
     */
    public HarmoniaTemplateEngine currentEngine() {
        return engine.currentEngine();
    }

    @Override
    public void renderTemplate(String template, RenderContext context, Appendable output) throws IOException {
        engine.renderTemplate(template, context, output);
    }

    @Override
    public void renderComponent(String component, Map<String, ?> parameters, Map<String, SlotContent> slots,
            RenderContext context, Appendable output) throws IOException {
        engine.renderComponent(component, parameters, slots, context, output);
    }
}
