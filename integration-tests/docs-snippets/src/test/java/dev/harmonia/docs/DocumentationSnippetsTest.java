package dev.harmonia.docs;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class DocumentationSnippetsTest {
    @Test
    void core_readme_example_renders_as_documented() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "greeting.html", "<p comp:text=\"${name}\">Name</p>"));

        assertEquals(
                "<p>Ada &amp; Grace</p>",
                engine.renderTemplate(
                        "greeting.html", RenderContext.strict(Map.of("name", "Ada & Grace"))));
    }

    @Test
    void grammar_and_security_snippets_render_as_documented() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "snippet.html",
                "<p comp:text=\"${profile.name + '!'}\"></p><a href=\"@{profileUrl}\">Profile</a>"));

        assertEquals(
                "<p>Ada!</p><a href=\"/profiles/ada?q=a&amp;b\">Profile</a>",
                engine.renderTemplate(
                        "snippet.html",
                        RenderContext.strict(Map.of("profile", Map.of("name", "Ada"), "profileUrl", "/profiles/ada?q=a&b"))));
    }

    @Test
    void framework_guides_use_direct_generated_registry_wiring() throws Exception {
        Path docs = Path.of("..", "..", "docs");
        for (String guide : List.of("quarkus.md", "micronaut.md", "spring.md")) {
            String text = Files.readString(docs.resolve(guide));
            assertTrue(text.contains("ComponentRegistryProvider"));
        }
        assertFalse(Files.readString(docs.resolve("quarkus.md")).contains("GeneratedApplicationRegistry.INSTANCE"));
        assertFalse(Files.readString(docs.resolve("micronaut.md")).contains("GeneratedApplicationRegistry.INSTANCE"));
        assertTrue(Files.readString(docs.resolve("native-image.md")).contains("generated application registry"));
        assertTrue(Files.readString(docs.resolve("thymeleaf-migration.md")).contains("**not** Thymeleaf-template compatible"));
    }
}
