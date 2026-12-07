package dev.harmonia.spring.dev;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.util.Map;
import java.util.Objects;

/** Reloads only registry-declared resources when their content digest changes. */
public final class HarmoniaDevMode implements TemplateEngine {
    private final ComponentRegistry registry;
    private final ClassLoader classLoader;
    private volatile String digest = "";
    private volatile HarmoniaTemplateEngine engine;

    public HarmoniaDevMode(ComponentRegistry registry, ClassLoader classLoader) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.classLoader = Objects.requireNonNull(classLoader, "classLoader");
    }

    public HarmoniaTemplateEngine currentEngine() {
        Map<String, SourceResource> resources = RegistryTemplateLoader.load(registry, classLoader);
        String nextDigest = resources.values().stream().map(SourceResource::sha256).sorted()
                .reduce("", (left, right) -> left + right);
        HarmoniaTemplateEngine current = engine;
        if (current == null || !nextDigest.equals(digest)) {
            synchronized (this) {
                if (engine == null || !nextDigest.equals(digest)) {
                    engine = new HarmoniaTemplateEngine(resources, registry);
                    digest = nextDigest;
                }
                current = engine;
            }
        }
        return current;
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
