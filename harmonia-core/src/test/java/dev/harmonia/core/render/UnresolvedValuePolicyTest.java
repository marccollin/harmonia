package dev.harmonia.core.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.api.render.UnresolvedValuePolicy;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class UnresolvedValuePolicyTest {
    private final HarmoniaTemplateEngine engine =
            HarmoniaTemplateEngine.fromStrings(Map.of("page.html", "<p>${missing}</p>"));

    @Test
    void applies_each_unresolved_policy_with_location_and_redacted_diagnostic() {
        RenderingException exception = assertThrows(
                RenderingException.class,
                () -> engine.renderTemplate("page.html", RenderContext.strict(Map.of())));
        assertEquals(true, exception.getMessage().contains("page.html:1:4"));

        assertEquals("<p></p>", engine.renderTemplate("page.html", context(UnresolvedValuePolicy.EMPTY, List.of())));
        assertEquals("<p>${missing}</p>", engine.renderTemplate("page.html", context(UnresolvedValuePolicy.ORIGINAL, List.of())));

        java.util.ArrayList<String> diagnostics = new java.util.ArrayList<>();
        assertEquals("<p></p>", engine.renderTemplate("page.html", context(UnresolvedValuePolicy.LOG, diagnostics)));
        assertEquals(1, diagnostics.size());
        assertEquals(true, diagnostics.get(0).startsWith("UNRESOLVED_VALUE:"));
    }

    private static RenderContext context(UnresolvedValuePolicy policy, List<String> ignored) {
        return new RenderContext(Map.of(), java.util.Locale.ROOT, policy, diagnostic -> { });
    }

    private static RenderContext context(UnresolvedValuePolicy policy, java.util.ArrayList<String> diagnostics) {
        return new RenderContext(
                Map.of(),
                java.util.Locale.ROOT,
                policy,
                diagnostic -> diagnostics.add(diagnostic.code() + ":" + diagnostic.message()));
    }
}
