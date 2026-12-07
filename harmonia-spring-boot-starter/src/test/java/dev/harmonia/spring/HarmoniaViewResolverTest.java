package dev.harmonia.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.core.HarmoniaTemplateEngine;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.servlet.View;

final class HarmoniaViewResolverTest {
    @Test
    void resolves_short_view_names_under_the_default_templates_prefix() throws Exception {
        HarmoniaViewResolver resolver = new HarmoniaViewResolver(
                HarmoniaTemplateEngine.fromStrings(Map.of("templates/home.html", "<h1>Home</h1>")));

        assertEquals("<h1>Home</h1>", render(resolver, "home"));
    }

    @Test
    void resolves_short_view_names_under_a_configured_classpath_prefix() throws Exception {
        HarmoniaViewResolver resolver = new HarmoniaViewResolver(
                HarmoniaTemplateEngine.fromStrings(Map.of("my-templates/home.html", "<h1>Custom</h1>")),
                dev.harmonia.api.render.MessageResolver.NONE,
                "classpath:/my-templates/");

        assertEquals("<h1>Custom</h1>", render(resolver, "home"));
    }

    @Test
    void preserves_explicit_html_registry_paths() throws Exception {
        HarmoniaViewResolver resolver = new HarmoniaViewResolver(
                HarmoniaTemplateEngine.fromStrings(Map.of("views/home.html", "<h1>Explicit</h1>")));

        assertEquals("<h1>Explicit</h1>", render(resolver, "views/home.html"));
    }

    private static String render(HarmoniaViewResolver resolver, String viewName) throws Exception {
        View view = resolver.resolveViewName(viewName, Locale.ROOT);
        MockHttpServletResponse response = new MockHttpServletResponse();
        view.render(Map.of(), new MockHttpServletRequest(), response);
        return response.getContentAsString();
    }
}
