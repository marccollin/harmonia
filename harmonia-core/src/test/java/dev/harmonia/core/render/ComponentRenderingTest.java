package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class ComponentRenderingTest {
    @Test
    void renders_named_fills_fallback_and_defaulted_parameters() {
        ComponentContract card = new ComponentContract(
                "card", "example.Card", "card.html", "digest",
                List.of(new ParameterContract("title", "java.lang.String", false,
                        ParameterContract.DefaultKind.LITERAL, Optional.of("Default"), Optional.empty())),
                List.of(new SlotContract("header", false, true), new SlotContract("default", false, true)),
                List.of());
        HarmoniaTemplateEngine engine = engine(card, Map.of(
                "card.html", "<article><h1>${title}</h1><header><comp:slot name=\"header\">fallback</comp:slot></header>"
                        + "<main><comp:slot name=\"default\">empty</comp:slot></main></article>",
                "page.html", "<comp:card><comp:fill slot=\"header\">head</comp:fill>body</comp:card>"));
        assertEquals("<article><h1>Default</h1><header>head</header><main>body</main></article>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of())));
    }

    @Test
    void forwards_received_slots_to_a_child_component() {
        ComponentContract card = new ComponentContract("card", "example.Card", "card.html", "digest",
                List.of(), List.of(new SlotContract("header", false, true), new SlotContract("default", false, true)), List.of());
        ComponentContract layout = new ComponentContract("layout", "example.Layout", "layout.html", "digest",
                List.of(), List.of(new SlotContract("header", false, false), new SlotContract("default", false, false)), List.of());
        HarmoniaTemplateEngine engine = engine(List.of(card, layout), Map.of(
                "card.html", "<header><comp:slot name=\"header\">child-fallback</comp:slot></header>"
                        + "<main><comp:slot name=\"default\">empty</comp:slot></main>",
                "layout.html", "<comp:card><comp:fill slot=\"header\"><comp:slot name=\"header\"></comp:slot></comp:fill>"
                        + "<comp:fill slot=\"default\"><b><comp:slot name=\"default\"></comp:slot></b></comp:fill></comp:card>",
                "page.html", "<comp:layout><comp:fill slot=\"header\">H</comp:fill>body</comp:layout>",
                "bare.html", "<comp:layout></comp:layout>"));
        assertEquals("<header>H</header><main><b>body</b></main>",
                engine.renderTemplate("page.html", RenderContext.strict(Map.of())));
        assertEquals("<header>child-fallback</header><main><b></b></main>",
                engine.renderTemplate("bare.html", RenderContext.strict(Map.of())));
    }

    @Test
    void validates_required_slots_and_uses_implicit_children_without_default_slot() {
        ComponentContract panel = new ComponentContract("panel", "example.Panel", "panel.html", "digest",
                List.of(), List.of(new SlotContract("header", true, false), new SlotContract("children", false, true)), List.of());
        HarmoniaTemplateEngine engine = engine(panel, Map.of(
                "panel.html", "<section><comp:slot name=\"header\"></comp:slot><comp:slot name=\"children\">none</comp:slot></section>",
                "page.html", "<comp:panel><comp:fill slot=\"header\">H</comp:fill>body</comp:panel>",
                "missing.html", "<comp:panel></comp:panel>"));
        assertEquals("<section>Hbody</section>", engine.renderTemplate("page.html", RenderContext.strict(Map.of())));
        assertThrows(dev.harmonia.api.render.RenderingException.class,
                () -> engine.renderTemplate("missing.html", RenderContext.strict(Map.of())));
    }

    @Test
    void materializes_optional_parameters_without_literals_as_null_under_strict_resolution() throws Exception {
        ComponentContract card = new ComponentContract("card", "example.Card", "card.html", "digest",
                List.of(new ParameterContract("optional", "java.lang.String", false,
                        ParameterContract.DefaultKind.NULL, Optional.empty(), Optional.empty())),
                List.of(), List.of());
        HarmoniaTemplateEngine engine = engine(card, Map.of("card.html", "<p>${optional}</p>"));
        StringBuilder output = new StringBuilder();

        engine.renderComponent("card", Map.of(), Map.of(), RenderContext.strict(Map.of()), output);

        assertEquals("<p></p>", output.toString());
    }

    @Test
    void reuses_a_call_site_plan_across_renders_and_keeps_contract_errors() {
        ComponentContract badge = new ComponentContract("badge", "example.Badge", "badge.html", "digest",
                List.of(new ParameterContract("label", "java.lang.String", true,
                                ParameterContract.DefaultKind.NONE, Optional.empty(), Optional.empty()),
                        new ParameterContract("size", "int", false,
                                ParameterContract.DefaultKind.LITERAL, Optional.of("3"), Optional.empty())),
                List.of(new SlotContract("default", false, true)), List.of());
        HarmoniaTemplateEngine engine = engine(badge, Map.of(
                "badge.html", "<b>${label}:${size}:<comp:slot name=\"default\">-</comp:slot></b>",
                "page.html", "<comp:badge label=\"${name}\">${name}!</comp:badge>",
                "literal.html", "<comp:badge label=\"fixed\" size=\"${n}\"></comp:badge>",
                "unknown.html", "<comp:badge label=\"x\" other=\"y\"></comp:badge>",
                "missing.html", "<comp:badge></comp:badge>"));
        assertEquals("<b>A:3:A!</b>", engine.renderTemplate("page.html", RenderContext.strict(Map.of("name", "A"))));
        assertEquals("<b>B:3:B!</b>", engine.renderTemplate("page.html", RenderContext.strict(Map.of("name", "B"))));
        assertEquals("<b>fixed:7:-</b>", engine.renderTemplate("literal.html", RenderContext.strict(Map.of("n", 7))));
        for (int i = 0; i < 2; i++) {
            assertThrows(dev.harmonia.api.render.RenderingException.class,
                    () -> engine.renderTemplate("unknown.html", RenderContext.strict(Map.of())));
            assertThrows(dev.harmonia.api.render.RenderingException.class,
                    () -> engine.renderTemplate("missing.html", RenderContext.strict(Map.of())));
        }
    }

    @Test
    void component_parameters_shadow_context_variables_without_hiding_the_rest() {
        ComponentContract badge = new ComponentContract("badge", "example.Badge", "badge.html", "digest",
                List.of(new ParameterContract("label", "java.lang.String", true,
                        ParameterContract.DefaultKind.NONE, Optional.empty(), Optional.empty())),
                List.of(), List.of());
        HarmoniaTemplateEngine engine = engine(badge, Map.of(
                "badge.html", "<b>${label}/${extra}</b>",
                "page.html", "<comp:badge label=\"param\"></comp:badge>${label}"));
        assertEquals("<b>param/E</b>ctx", engine.renderTemplate("page.html",
                RenderContext.strict(Map.of("label", "ctx", "extra", "E"))));
    }

    private static HarmoniaTemplateEngine engine(ComponentContract contract, Map<String, String> source) {
        return engine(List.of(contract), source);
    }

    private static HarmoniaTemplateEngine engine(List<ComponentContract> contracts, Map<String, String> source) {
        Map<String, SourceResource> resources = new java.util.LinkedHashMap<>();
        source.forEach((name, content) -> resources.put(name, SourceResource.of(name, content, ResourceOrigin.APPLICATION, null)));
        ComponentRegistry registry = new ComponentRegistry() {
            @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
            @Override public String moduleId() { return "test:components"; }
            @Override public List<ComponentContract> components() { return contracts; }
            @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
            @Override public List<String> templateResources() { return List.copyOf(source.keySet()); }
        };
        return new HarmoniaTemplateEngine(resources, registry);
    }
}
