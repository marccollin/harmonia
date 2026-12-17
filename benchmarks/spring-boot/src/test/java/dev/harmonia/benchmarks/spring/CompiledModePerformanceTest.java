package dev.harmonia.benchmarks.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.ServiceLoader;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Guards the speed-up of compiled renderers over the interpreter. The ratio is measured in the same JVM, so it
 * is far more stable than absolute throughput; the threshold is well below the usual 3x to avoid flaky builds.
 */
class CompiledModePerformanceTest {
    private static final double MINIMUM_SPEEDUP = 1.8;
    private static final long WARMUP_NANOS = 1_500_000_000L;
    private static final long MEASURE_NANOS = 1_000_000_000L;

    private static HarmoniaTemplateEngine interpreted;
    private static HarmoniaTemplateEngine compiled;

    @BeforeAll
    static void engines() {
        ComponentRegistry registry = ServiceLoader.load(ComponentRegistryProvider.class)
                .findFirst().orElseThrow().registry();
        assertFalse(registry.compiledTemplates().isEmpty(), "the build must generate compiled renderers");
        var resources = RegistryTemplateLoader.load(registry, CompiledModePerformanceTest.class.getClassLoader());
        interpreted = new HarmoniaTemplateEngine(resources, registry, false);
        compiled = new HarmoniaTemplateEngine(resources, registry, true);
    }

    @ParameterizedTest
    @ValueSource(strings = {"orders.html", "orders-components.html"})
    void compiledRenderingIsFasterAndIdentical(String template) {
        RenderContext context = context(200);
        assertEquals(interpreted.renderTemplate(template, context), compiled.renderTemplate(template, context));

        double interpretedRate = throughput(interpreted, template, context);
        double compiledRate = throughput(compiled, template, context);
        double speedup = compiledRate / interpretedRate;
        System.out.printf("%s: interpreted %.0f pages/s, compiled %.0f pages/s, %.1fx%n",
                template, interpretedRate, compiledRate, speedup);
        assertTrue(speedup >= MINIMUM_SPEEDUP,
                template + " compiled speed-up was only " + speedup + "x (minimum " + MINIMUM_SPEEDUP + "x)");
    }

    @org.junit.jupiter.api.Test
    void componentCallsHonourTheirOwnDirectives() {
        RenderContext context = context(3);
        String html = compiled.renderTemplate("call-directives.html", context);
        assertEquals(interpreted.renderTemplate("call-directives.html", context), html);
        assertTrue(html.contains(">Delayed #1<") && html.contains(">Ready #2<") && html.contains(">Ready #3<"), html);
        assertTrue(html.contains(">with<") && html.contains(">unless<") && !html.contains("hidden"), html);
    }

    @org.junit.jupiter.api.Test
    void blocksRenderTheirContentWithoutAnElement() {
        RenderContext context = context(3);
        String html = compiled.renderTemplate("block.html", context);
        assertEquals(interpreted.renderTemplate("block.html", context), html);
        assertTrue(html.contains("<b>late 1</b>;<i>next 2</i>;<i>next 3</i>;"), html);
        assertTrue(html.contains("with") && !html.contains("hidden") && !html.contains("comp:"), html);
    }

    private static RenderContext context(int rows) {
        List<BenchmarkPage.Order> orders = new ArrayList<>();
        for (int i = 0; i < rows; i++) {
            orders.add(new BenchmarkPage.Order("H-" + (1000 + i), "Customer <" + i + ">", i + ".00 EUR",
                    i % 5 == 0, i % 5 == 0 ? "Delayed" : "Ready"));
        }
        return RenderContext.strict(Map.of("title", "Orders & co", "orders", orders));
    }

    private static double throughput(HarmoniaTemplateEngine engine, String template, RenderContext context) {
        long sink = 0;
        long warmupEnd = System.nanoTime() + WARMUP_NANOS;
        while (System.nanoTime() < warmupEnd) {
            sink += engine.renderTemplate(template, context).length();
        }
        long count = 0;
        long start = System.nanoTime();
        long end = start + MEASURE_NANOS;
        while (System.nanoTime() < end) {
            sink += engine.renderTemplate(template, context).length();
            count++;
        }
        assertTrue(sink > 0);
        return count / ((System.nanoTime() - start) / 1e9);
    }
}
