package dev.harmonia.samples.micronaut;

import dev.harmonia.api.TemplateEntryPoint;
import java.util.List;

public final class SampleViewModels {
    private SampleViewModels() {
    }

    @TemplateEntryPoint(template = "views/dashboard.html")
    public record DashboardView(
            Store store,
            User user,
            List<Statistic> stats,
            List<Order> orders,
            String ordersUrl,
            boolean hasAlerts) {
    }

    @TemplateEntryPoint(template = "views/orders.html")
    public record OrdersView(List<Order> orders) {
    }

    public record Store(String name, String environment) {
    }

    public record User(String name, String role) {
    }

    public record Statistic(String label, Object value) {
    }

    public record Order(
            String number,
            String customer,
            String total,
            String status,
            boolean delayed) {
    }
}
