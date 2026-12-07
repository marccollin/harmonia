package dev.harmonia.core.security;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTimeout;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.cache.CanonicalValueEncoder;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.validation.ComponentCycleDetector;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

final class SecurityHardeningTest {
    @Test
    void parser_terminates_for_seeded_adversarial_markup() {
        Random random = new Random(0x4841524d4f4e4941L);
        String alphabet = "<>/!-'\"=abc \n";
        HtmlTemplateParser parser = new HtmlTemplateParser();

        assertTimeout(Duration.ofSeconds(10), () -> {
            for (int caseNumber = 0; caseNumber < 1_000; caseNumber++) {
                StringBuilder input = new StringBuilder();
                for (int index = 0; index < 256; index++) {
                    input.append(alphabet.charAt(random.nextInt(alphabet.length())));
                }
                try {
                    parser.parse(SourceResource.of("fuzz-" + caseNumber + ".html", input.toString(), ResourceOrigin.APPLICATION, null));
                } catch (RuntimeException expectedMalformedInput) {
                    // Rejection is expected; termination and parser containment are the contract.
                }
            }
        });
    }

    @Test
    void escaping_blocks_markup_and_obfuscated_dangerous_urls() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "attack.html", "<a href=\"@{url}\" title=\"${input}\"><span comp:text=\"${input}\"></span></a>"));

        for (String url : List.of("javascript:alert(1)", "JaVaScRiPt:alert(1)", "data:text/html,x", "\u0000javascript:alert(1)")) {
            assertEquals(
                    "<a href=\"#\" title=\"&quot;&amp;&lt;script&gt;\"><span>\"&amp;&lt;script&gt;</span></a>",
                    engine.renderTemplate("attack.html", RenderContext.strict(Map.of("url", url, "input", "\"&<script>"))));
        }
    }

    @Test
    void forbidden_object_methods_cannot_be_invoked_without_a_generated_accessor() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "method.html", "<p>${target.getClass()}</p><p>${target.toString()}</p>"));

        assertThrows(RenderingException.class, () -> engine.renderTemplate(
                "method.html", RenderContext.strict(Map.of("target", new Object()))));
    }

    @Test
    void oversized_component_graph_and_cyclic_cache_key_are_rejected_or_reported() {
        int size = 256;
        List<dev.harmonia.core.ast.template.Template> templates = new ArrayList<>();
        List<ComponentContract> contracts = new ArrayList<>();
        for (int index = 0; index < size; index++) {
            String name = "component" + index;
            String target = "component" + ((index + 1) % size);
            String path = name + ".html";
            templates.add(new HtmlTemplateParser().parse(SourceResource.of(
                    path, "<comp:" + target + "></comp:" + target + ">", ResourceOrigin.APPLICATION, null)));
            contracts.add(new ComponentContract(name, "example." + name, path, "digest", List.of(), List.of(), List.of()));
        }
        assertEquals(1, new ComponentCycleDetector().detect(templates, contracts).size());

        List<Object> cycle = new ArrayList<>();
        cycle.add(cycle);
        assertFalse(new CanonicalValueEncoder(100, 1_000).encode(cycle).isPresent());
        assertFalse(new CanonicalValueEncoder(10, 64).encode(List.of("x".repeat(65))).isPresent());
    }
}
