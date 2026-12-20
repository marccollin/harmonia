package dev.harmonia.core;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assumptions.assumeTrue;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.render.RenderContext;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.attribute.FileTime;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

class DevelopmentTemplateEngineTest {
    private static final ComponentRegistry REGISTRY = new TestRegistry();

    @TempDir
    Path directory;

    @Test
    void anEditedTemplateShowsOnTheNextRenderAndAnUnchangedOneKeepsTheEngine() throws Exception {
        Path template = write("classes/page.html", "<p>${name} one</p>");
        DevelopmentTemplateEngine engine = new DevelopmentTemplateEngine(REGISTRY, classPath());

        assertEquals("<p>N one</p>", render(engine));
        assertSame(engine.currentEngine(), engine.currentEngine());

        var before = engine.currentEngine();
        edit(template, "<p>${name} two!</p>");
        assertEquals("<p>N two!</p>", render(engine));
        assertNotSame(before, engine.currentEngine());
    }

    @Test
    void aTouchedTemplateWithTheSameContentKeepsTheEngine() throws Exception {
        Path template = write("classes/page.html", "<p>${name}</p>");
        DevelopmentTemplateEngine engine = new DevelopmentTemplateEngine(REGISTRY, classPath());
        var current = engine.currentEngine();

        edit(template, "<p>${name}</p>");

        assertSame(current, engine.currentEngine());
    }

    @Test
    void sourceRootsComeBeforeTheClassPath() throws Exception {
        write("classes/page.html", "<p>class path</p>");
        Path source = write("src/main/resources/page.html", "<p>source ${name}</p>");
        DevelopmentTemplateEngine engine = new DevelopmentTemplateEngine(REGISTRY, classPath(),
                List.of(directory.resolve("missing"), directory.resolve("src/main/resources")));

        assertEquals("<p>source N</p>", render(engine));

        edit(source, "<p>saved ${name}</p>");
        assertEquals("<p>saved N</p>", render(engine));

        // Without the source file, the class path copy is used again.
        Files.delete(source);
        assertEquals("<p>class path</p>", render(engine));
    }

    @Test
    void unchangedTemplatesAreNotReadAgain() throws Exception {
        assumeTrue(directory.getFileSystem().supportedFileAttributeViews().contains("posix"));
        Path template = write("classes/page.html", "<p>${name}</p>");
        DevelopmentTemplateEngine engine = new DevelopmentTemplateEngine(REGISTRY, classPath());
        assertEquals("<p>N</p>", render(engine));

        // The file can no longer be read, only examined: rendering still works because it is not read.
        Files.setPosixFilePermissions(template, PosixFilePermissions.fromString("---------"));
        try {
            assumeTrue(!Files.isReadable(template), "the test runs with permissions that ignore file modes");
            assertEquals("<p>N</p>", render(engine));
        } finally {
            Files.setPosixFilePermissions(template, PosixFilePermissions.fromString("rw-------"));
        }
    }

    @Test
    void templatesServedOnlyAsStreamsAreComparedByContentOnEveryRender() {
        Map<String, String> served = new java.util.concurrent.ConcurrentHashMap<>(Map.of("page.html", "<p>one</p>"));
        ClassLoader streams = new ClassLoader(null) {
            @Override
            public java.io.InputStream getResourceAsStream(String name) {
                String content = served.get(name);
                return content == null ? null : new java.io.ByteArrayInputStream(content.getBytes(
                        java.nio.charset.StandardCharsets.UTF_8));
            }
        };
        DevelopmentTemplateEngine engine = new DevelopmentTemplateEngine(REGISTRY, streams);
        var current = engine.currentEngine();
        assertEquals("<p>one</p>", render(engine));
        assertSame(current, engine.currentEngine());

        served.put("page.html", "<p>two</p>");
        assertEquals("<p>two</p>", render(engine));
    }

    private String render(DevelopmentTemplateEngine engine) {
        return engine.renderTemplate("page.html", RenderContext.strict(Map.of("name", "N")));
    }

    private Path write(String path, String content) throws Exception {
        Path file = directory.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
        return file;
    }

    /** Rewrites {@code file} with a later modification time, as an editor's save does. */
    private static void edit(Path file, String content) throws Exception {
        FileTime before = Files.getLastModifiedTime(file);
        Files.writeString(file, content);
        Files.setLastModifiedTime(file, FileTime.fromMillis(before.toMillis() + 2_000));
    }

    private ClassLoader classPath() throws Exception {
        return new URLClassLoader(new URL[] {directory.resolve("classes").toUri().toURL()}, null);
    }

    private record TestRegistry() implements ComponentRegistry {
        @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
        @Override public String moduleId() { return "test"; }
        @Override public List<ComponentContract> components() { return List.of(); }
        @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
        @Override public List<String> templateResources() { return List.of("page.html"); }
    }
}
