package dev.harmonia.benchmarks.spring;

import dev.harmonia.api.TemplateEntryPoint;
import java.util.List;

@TemplateEntryPoint(template = "orders.html")
public record BenchmarkPage(String title, List<Order> orders) {
    public record Order(String number, String customer, String total, boolean delayed, String status) {
    }
}
