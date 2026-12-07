package dev.harmonia.quarkus.runtime;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.util.Map;

/** Quarkus dev-mode wrapper refreshed after the deployment watched-file build item fires. */
public final class HarmoniaDevMode implements TemplateEngine {
    private final ComponentRegistry registry;
    private final ClassLoader classLoader;
    private volatile String digest = "";
    private volatile HarmoniaTemplateEngine engine;

    public HarmoniaDevMode(ComponentRegistry registry, ClassLoader classLoader) {
        this.registry = registry;
        this.classLoader = classLoader;
    }

    public HarmoniaTemplateEngine currentEngine() {
        Map<String, SourceResource> resources = RegistryTemplateLoader.load(registry, classLoader);
        String nextDigest = resources.values().stream().map(SourceResource::sha256).sorted()
                .reduce("", (left, right) -> left + right);
        if (engine == null || !nextDigest.equals(digest)) {
            synchronized (this) {
                if (engine == null || !nextDigest.equals(digest)) {
                    engine = new HarmoniaTemplateEngine(resources, registry);
                    digest = nextDigest;
                }
            }
        }
        return engine;
    }

    @Override
    public void renderTemplate(String template, RenderContext context, Appendable output) throws IOException {
        currentEngine().renderTemplate(template, context, output);
    }

    @Override
    public void renderComponent(String component, Map<String, ?> parameters, Map<String, SlotContent> slots,
            RenderContext context, Appendable output) throws IOException {
        currentEngine().renderComponent(component, parameters, slots, context, output);
    }
}
