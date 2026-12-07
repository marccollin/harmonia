package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import java.util.List;
import org.junit.jupiter.api.Test;

class ComponentCycleDetectorTest {
    @Test
    void reportsTheCompleteIndirectCycle() {
        var templates = List.of(
                new HtmlTemplateParser().parse(SourceResource.of(
                        "a.html", "<comp:b></comp:b>", ResourceOrigin.APPLICATION, null)),
                new HtmlTemplateParser().parse(SourceResource.of(
                        "b.html", "<comp:c></comp:c>", ResourceOrigin.APPLICATION, null)),
                new HtmlTemplateParser().parse(SourceResource.of(
                        "c.html", "<comp:a></comp:a>", ResourceOrigin.APPLICATION, null)));
        var components = List.of(component("a", "a.html"), component("b", "b.html"), component("c", "c.html"));

        var diagnostics = new ComponentCycleDetector().detect(templates, components);

        assertEquals(1, diagnostics.size());
        assertEquals(DiagnosticCode.COMPONENT_CYCLE, diagnostics.get(0).code());
        assertEquals("a -> b -> c -> a", diagnostics.get(0).message());
        assertEquals(3, diagnostics.get(0).relatedSpans().size());
    }

    private static ComponentContract component(String name, String path) {
        return new ComponentContract(name, "example." + name, path, "digest", List.of(), List.of(), List.of());
    }
}
