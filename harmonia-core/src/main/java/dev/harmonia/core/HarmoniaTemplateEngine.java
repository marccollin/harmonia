package dev.harmonia.core;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.render.RenderProgramExecutor;
import dev.harmonia.core.render.ComponentRenderer;
import dev.harmonia.core.render.program.RenderProgram;
import dev.harmonia.core.render.program.RenderProgramCompiler;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Compiles a fixed set of template resources at construction and renders from their prepared programs.
 *
 * <p>Component rendering is available only when the engine is created with a component registry.
 */
public final class HarmoniaTemplateEngine implements TemplateEngine {
    private final Map<String, RenderProgram> templates;
    /** Length of the last in-memory render of each template, used to size the next buffer. */
    private final Map<String, AtomicInteger> sizes;
    private final RenderProgramExecutor executor;
    private final ComponentRenderer components;

    public HarmoniaTemplateEngine(Map<String, SourceResource> resources, ModelAccessorRegistry accessors) {
        this(resources, accessors, null);
    }

    /** Creates an engine that can render registered components and their templates. */
    public HarmoniaTemplateEngine(Map<String, SourceResource> resources, ComponentRegistry registry) {
        this(resources, registry, !"false".equalsIgnoreCase(System.getProperty("harmonia.compiled")));
    }

    /**
     * Creates an engine that, when {@code compiled} is true, renders with the build-time generated
     * renderers of {@code registry} for every template whose source still matches; others are interpreted.
     */
    public HarmoniaTemplateEngine(
            Map<String, SourceResource> resources, ComponentRegistry registry, boolean compiled) {
        this(resources, Objects.requireNonNull(registry, "registry").accessors(), registry, compiled);
    }

    private HarmoniaTemplateEngine(
            Map<String, SourceResource> resources, ModelAccessorRegistry accessors, ComponentRegistry registry) {
        this(resources, accessors, registry, false);
    }

    private HarmoniaTemplateEngine(
            Map<String, SourceResource> resources, ModelAccessorRegistry accessors, ComponentRegistry registry,
            boolean compiled) {
        Objects.requireNonNull(resources, "resources");
        Objects.requireNonNull(accessors, "accessors");
        Map<String, RenderProgram> programs = new LinkedHashMap<>();
        HtmlTemplateParser parser = new HtmlTemplateParser();
        ExpressionParser expressions = new ExpressionParser();
        RenderProgramCompiler compiler = new RenderProgramCompiler(expressions);
        resources.forEach((name, resource) -> programs.put(name, compiler.compile(parser.parse(resource))));
        templates = Map.copyOf(programs);
        Map<String, AtomicInteger> hints = new LinkedHashMap<>();
        templates.keySet().forEach(name -> hints.put(name, new AtomicInteger(256)));
        sizes = Map.copyOf(hints);
        executor = new RenderProgramExecutor(new ExpressionEvaluator(accessors), expressions);
        executor.prepare(templates.values());
        components = registry == null ? null : new ComponentRenderer(registry, templates, executor);
        executor.setComponentRenderer(components);
        if (compiled && registry != null) {
            executor.bind(templates, registry.compiledTemplates());
        }
    }

    /** Creates an engine without component support from in-memory template strings. */
    public static HarmoniaTemplateEngine fromStrings(Map<String, String> templates) {
        Map<String, SourceResource> resources = new LinkedHashMap<>();
        templates.forEach((path, content) -> resources.put(path, SourceResource.of(path, content, ResourceOrigin.APPLICATION, null)));
        return new HarmoniaTemplateEngine(resources, type -> java.util.Optional.empty());
    }

    @Override
    public String renderTemplate(String template, RenderContext context) {
        AtomicInteger hint = sizes.get(template);
        if (hint == null) {
            return TemplateEngine.super.renderTemplate(template, context);
        }
        StringBuilder output = new StringBuilder(hint.get() + 64);
        try {
            renderTemplate(template, context, output);
        } catch (IOException exception) {
            throw new RenderingException("Unexpected failure writing to an in-memory buffer", exception);
        }
        hint.set(output.length());
        return output.toString();
    }

    @Override
    /** Renders a compiled template, failing if the path is not registered. */
    public void renderTemplate(String template, RenderContext context, Appendable output) throws IOException {
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(output, "output");
        RenderProgram program = templates.get(template);
        if (program == null) {
            throw new RenderingException("Unknown template " + template);
        }
        executor.execute(program, context, output);
    }

    @Override
    /** Renders a registered component; this engine must have been created with a registry. */
    public void renderComponent(
            String component,
            Map<String, ?> parameters,
            Map<String, SlotContent> slots,
            RenderContext context,
            Appendable output) throws IOException {
        Objects.requireNonNull(component, "component");
        Objects.requireNonNull(parameters, "parameters");
        Objects.requireNonNull(slots, "slots");
        Objects.requireNonNull(context, "context");
        Objects.requireNonNull(output, "output");
        if (components == null) {
            throw new RenderingException("Component rendering requires a ComponentRegistry");
        }
        components.render(component, parameters, slots, context, output);
    }
}
