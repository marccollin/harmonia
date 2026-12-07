package dev.harmonia.core.benchmark;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.cache.CacheKey;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.cache.DefaultFragmentCache;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.type.TypeSignatureParser;
import dev.harmonia.core.validation.TemplateTypeValidator;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

/**
 * Functional workload baselines intentionally avoid wall-clock assertions. They run in normal
 * verification and catch semantic regressions in parser, render, allocation-shaped output, and cache paths.
 */
final class BenchmarkBaselineTest {
    @Test
    void parser_baseline_preserves_all_repeated_nodes() {
        String markup = "<ul>" + "<li title=\"item\">value</li>".repeat(1_000) + "</ul>";
        var template = new HtmlTemplateParser().parse(SourceResource.of("parser-baseline.html", markup, ResourceOrigin.APPLICATION, null));
        assertEquals(1, template.nodes().size());
        assertEquals(1_000, ((dev.harmonia.core.ast.template.ElementNode) template.nodes().get(0)).children().size());
    }

    @Test
    void render_baseline_streams_the_same_deterministic_workload() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "render-baseline.html", "<ul><li comp:each=\"item,state : ${items}\" comp:text=\"${state.count + ':' + item}\"></li></ul>"));
        String rendered = engine.renderTemplate(
                "render-baseline.html", RenderContext.strict(Map.of("items", java.util.stream.IntStream.range(0, 1_000).boxed().toList())));
        assertTrue(rendered.startsWith("<ul><li>1:0</li>"));
        assertTrue(rendered.endsWith("<li>1000:999</li></ul>"));
    }

    @Test
    void allocation_baseline_keeps_repeated_streamed_output_bounded_by_the_workload() {
        HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
                "allocation-baseline.html", "<p comp:text=\"${name}\"></p>"));
        String last = "";
        for (int index = 0; index < 1_000; index++) {
            last = engine.renderTemplate(
                    "allocation-baseline.html", RenderContext.strict(Map.of("name", "user-" + index)));
        }
        assertEquals("<p>user-999</p>", last);
    }

    @Test
    void cache_baseline_has_one_miss_then_stable_hits() {
        DefaultFragmentCache cache = new DefaultFragmentCache(8, 8_192);
        CacheKey key = new CacheKey("benchmark:card", 1, 0, "digest", List.of("Ada"), Map.of(), null);
        assertTrue(cache.get(key).isEmpty());
        cache.put(key, "<p>Ada</p>");
        for (int index = 0; index < 1_000; index++) {
            assertEquals("<p>Ada</p>", cache.get(key).orElseThrow());
        }
        assertEquals(1_000, cache.statistics().hits());
        assertEquals(1, cache.statistics().misses());
    }

    @Test
    void tier2_clean_build_timing_scenario_parses_each_distinct_signature_once() {
        TypeSignatureParser parser = new TypeSignatureParser();
        List<String> signatures = java.util.stream.IntStream.range(0, 1_000)
                .mapToObj(index -> "java.util.List<example.Product" + index + ">")
                .toList();

        long firstPass = elapsed(() -> signatures.forEach(parser::parse));
        long cachedPass = elapsed(() -> signatures.forEach(parser::parse));

        assertEquals(1_000, parser.cacheSize());
        assertTrue(cachedPass <= firstPass * 2 + 1_000_000L);
    }

    @Test
    void tier2_validation_stays_within_twenty_percent_of_tier1_for_the_same_ast_walk() {
        String markup = "<section>"
                + "<p>static benchmark content</p>".repeat(1_000)
                + "<p comp:text=\"${product.name}\"></p>".repeat(10)
                + "</section>";
        SourceResource resource = SourceResource.of(
                "components/benchmark.html", markup, ResourceOrigin.APPLICATION, null);
        var product = new dev.harmonia.api.access.StaticTypeContract(
                "example.Product",
                List.of(new dev.harmonia.api.access.StaticMemberContract(
                        "name",
                        dev.harmonia.api.access.StaticMemberContract.Kind.PROPERTY,
                        List.of(),
                        "java.lang.String")));
        var component = new dev.harmonia.api.registry.ComponentContract(
                "benchmark",
                "example.Benchmark",
                "components/benchmark.html",
                "digest",
                List.of(new dev.harmonia.api.registry.ParameterContract(
                        "product",
                        "example.Product",
                        true,
                        dev.harmonia.api.registry.ParameterContract.DefaultKind.NONE,
                        java.util.Optional.empty(),
                        java.util.Optional.empty())),
                List.of(),
                List.of());
        var validator = new TemplateTypeValidator(
                dev.harmonia.api.access.StaticTypeRegistry.of(List.of(product)),
                List.of(component),
                List.of());

        for (int index = 0; index < 5; index++) {
            var template = new HtmlTemplateParser().parse(resource);
            new dev.harmonia.core.validation.TemplateValidator()
                    .validate(List.of(template), List.of(component));
            validator.validate(List.of(template));
        }
        long tier1 = median(9, () -> {
            var template = new HtmlTemplateParser().parse(resource);
            new dev.harmonia.core.validation.TemplateValidator()
                    .validate(List.of(template), List.of(component));
        });
        long tier2 = median(9, () -> {
            var template = new HtmlTemplateParser().parse(resource);
            new dev.harmonia.core.validation.TemplateValidator()
                    .validate(List.of(template), List.of(component));
            validator.validate(List.of(template));
        });

        assertTrue(tier2 <= tier1 * 1.20, "Tier 1=" + tier1 + "ns, Tier 2=" + tier2 + "ns");
    }

    private static long elapsed(Runnable operation) {
        long start = System.nanoTime();
        operation.run();
        return System.nanoTime() - start;
    }

    private static long median(int repetitions, Runnable operation) {
        long[] values = new long[repetitions];
        for (int index = 0; index < repetitions; index++) {
            values[index] = elapsed(operation);
        }
        java.util.Arrays.sort(values);
        return values[values.length / 2];
    }

}
