package dev.harmonia.benchmarks.spring;

import dev.harmonia.api.TemplateEntryPoint;
import java.util.List;

/**
 * Build-time schema of {@code orders-components.html}: it gets the same variables as {@code orders.html},
 * passed the same way. It lets the build check the page's expressions and read {@code Order} properties
 * directly in the compiled renderer.
 */
@TemplateEntryPoint(template = "orders-components.html")
public record ComponentsPage(String title, List<BenchmarkPage.Order> orders) {
}
