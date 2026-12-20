package dev.harmonia.core;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.io.InputStream;
import java.net.URISyntaxException;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.InvalidPathException;
import java.nio.file.Path;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * Renders with the registry's templates as they are now, so an edited template shows on the next request
 * without a restart. The Spring, Quarkus and Micronaut development modes all use it.
 *
 * <p>Each template is read from the first source root that has it, such as {@code src/main/resources}, so a
 * save in the editor is enough, and otherwise from the class path, which the IDE or build must update. Each
 * render only compares the modification time and size of the template files; the templates are read again
 * only when one of them changed, and the engine is rebuilt only when their content did. Templates inside a
 * jar are read once; a template the class loader serves in another way, which has no modification time, is
 * read again on every render and compared by content. Only templates the registry declares are reloaded: a
 * new template, or a change to Java code such as a component's parameters, needs a build.
 */
public final class DevelopmentTemplateEngine implements TemplateEngine {
    private final ComponentRegistry registry;
    private final ClassLoader classLoader;
    private final List<Path> sourceRoots;
    private volatile Snapshot snapshot;

    public DevelopmentTemplateEngine(ComponentRegistry registry, ClassLoader classLoader) {
        this(registry, classLoader, List.of());
    }

    /**
     * @param sourceRoots directories searched, in order, before the class path, for each template path the
     *                    registry declares; relative paths are resolved against the working directory
     */
    public DevelopmentTemplateEngine(ComponentRegistry registry, ClassLoader classLoader, List<Path> sourceRoots) {
        this.registry = Objects.requireNonNull(registry, "registry");
        this.classLoader = Objects.requireNonNull(classLoader, "classLoader");
        this.sourceRoots = List.copyOf(Objects.requireNonNull(sourceRoots, "sourceRoots"));
    }

    /**
     * The engine for the templates as they are now.
     *
     * @throws IllegalStateException if a declared template is missing or cannot be read
     */
    public HarmoniaTemplateEngine currentEngine() {
        Snapshot current = snapshot;
        if (current != null && !current.changed()) {
            return current.engine();
        }
        synchronized (this) {
            current = snapshot;
            if (current != null && !current.changed()) {
                return current.engine();
            }
            Snapshot next = load(current);
            snapshot = next;
            return next.engine();
        }
    }

    /** Reads every template and keeps {@code previous}'s engine when their content is the same. */
    private Snapshot load(Snapshot previous) {
        List<String> paths = registry.templateResources();
        Template[] templates = new Template[paths.size()];
        Map<String, SourceResource> resources = new LinkedHashMap<>();
        StringBuilder digest = new StringBuilder();
        for (int index = 0; index < templates.length; index++) {
            String path = paths.get(index);
            // The stamp is taken before the content: a change made while reading shows on the next request.
            Template template = locate(path);
            templates[index] = template;
            SourceResource resource =
                    SourceResource.of(path, template.read(classLoader), ResourceOrigin.APPLICATION, null);
            resources.put(path, resource);
            digest.append(path).append('=').append(resource.sha256()).append(';');
        }
        String content = digest.toString();
        HarmoniaTemplateEngine engine = previous != null && previous.digest().equals(content)
                ? previous.engine()
                : new HarmoniaTemplateEngine(Map.copyOf(resources), registry);
        return new Snapshot(engine, content, templates);
    }

    private Template locate(String path) {
        for (Path root : sourceRoots) {
            Path file = file(root, path);
            if (file != null && Files.isRegularFile(file)) {
                return new Template(path, file, null, stamp(file));
            }
        }
        URL url = classLoader.getResource(path);
        if (url == null) {
            // Served only as a stream, if at all: read again on every render.
            return new Template(path, null, null, Stamp.UNKNOWN);
        }
        if ("file".equals(url.getProtocol())) {
            try {
                Path file = Path.of(url.toURI());
                return new Template(path, file, url, stamp(file));
            } catch (URISyntaxException | IllegalArgumentException exception) {
                return new Template(path, null, url, Stamp.UNKNOWN);
            }
        }
        return new Template(path, null, url, "jar".equals(url.getProtocol()) ? Stamp.FIXED : Stamp.UNKNOWN);
    }

    /** The file for {@code path} under {@code root}, or null when the path leaves the root. */
    private static Path file(Path root, String path) {
        try {
            Path base = root.toAbsolutePath().normalize();
            Path file = base.resolve(path).normalize();
            return file.startsWith(base) ? file : null;
        } catch (InvalidPathException exception) {
            return null;
        }
    }

    private static Stamp stamp(Path file) {
        try {
            BasicFileAttributes attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return new Stamp(attributes.lastModifiedTime().toMillis(), attributes.size());
        } catch (IOException exception) {
            return Stamp.MISSING;
        }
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

    /** The engine for one state of the templates, and how to tell whether they changed since. */
    private record Snapshot(HarmoniaTemplateEngine engine, String digest, Template[] templates) {
        boolean changed() {
            for (Template template : templates) {
                if (template.stamp() == Stamp.UNKNOWN
                        || template.file() != null && !template.stamp().equals(stamp(template.file()))) {
                    return true;
                }
            }
            return false;
        }
    }

    /** Where a template was read from: a file, a class path resource, or neither when only a stream is served. */
    private record Template(String path, Path file, URL url, Stamp stamp) {
        String read(ClassLoader classLoader) {
            try {
                if (file != null) {
                    return Files.readString(file, StandardCharsets.UTF_8);
                }
                try (InputStream stream = url != null ? url.openStream() : classLoader.getResourceAsStream(path)) {
                    if (stream == null) {
                        throw new IllegalStateException("Generated registry template resource is missing: " + path);
                    }
                    return new String(stream.readAllBytes(), StandardCharsets.UTF_8);
                }
            } catch (IOException exception) {
                throw new IllegalStateException("Cannot read generated registry template resource: " + path, exception);
            }
        }
    }

    /**
     * Modification time and size of a template file; {@link #FIXED} for a resource in a jar, which does not
     * change, and {@link #UNKNOWN} for one that can only be compared by reading it.
     */
    private record Stamp(long modified, long size) {
        static final Stamp FIXED = new Stamp(-1, -1);
        static final Stamp MISSING = new Stamp(-2, -2);
        static final Stamp UNKNOWN = new Stamp(-3, -3);
    }
}
