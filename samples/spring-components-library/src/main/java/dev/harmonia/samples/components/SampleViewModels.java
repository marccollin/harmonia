package dev.harmonia.samples.components;

import dev.harmonia.api.TemplateEntryPoint;
import java.util.List;
import java.util.Map;

public final class SampleViewModels {
    private SampleViewModels() {
    }

    @TemplateEntryPoint(template = "views/store.html")
    public record StoreView(
            Map<String, Object> user,
            List<Map<String, String>> navigation,
            Map<String, Object> alert,
            List<Map<String, Object>> metrics,
            List<Product> products,
            List<Activity> activities,
            List<Map<String, Object>> orders) {
    }

    @TemplateEntryPoint(template = "views/syntax.html")
    public record SyntaxView(
            Map<String, Object> profile,
            int score,
            int threshold,
            boolean enabled,
            boolean admin,
            Object nullable,
            String blank,
            List<String> items,
            Map<String, String> settings,
            String word,
            Object runtimeProfile,
            SyntaxShowcase syntax,
            String unsafeHtml,
            String trustedHtml,
            String safeUrl,
            String dangerousUrl) {
    }
}
