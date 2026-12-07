package dev.harmonia.samples.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.List;
import java.util.Map;

@SpringBootApplication
public class SpringSample {
    public static void main(String[] arguments) {
        SpringApplication.run(SpringSample.class, arguments);
    }

    @Bean
    ComponentRegistry generatedApplicationRegistry() {
        return GeneratedApplicationRegistry.INSTANCE;
    }

    @RestController
    static class DashboardController {
        private final TemplateEngine engine;

        DashboardController(TemplateEngine engine) {
            this.engine = engine;
        }

        @GetMapping("/")
        String dashboard() {
            return engine.renderTemplate(
                    "views/dashboard.html",
                    dev.harmonia.api.render.RenderContext.strict(dashboardContext()));
        }

        @GetMapping("/dashboard/orders")
        String orders() {
            return engine.renderTemplate(
                    "views/orders.html",
                    dev.harmonia.api.render.RenderContext.strict(dashboardContext()));
        }
    }

    private static Map<String, Object> dashboardContext() {
        List<Map<String, Object>> orders = List.of(
                Map.of("number", "H-1042", "customer", "Ada Lovelace", "total", "129.90 EUR",
                        "status", "Prête", "delayed", false),
                Map.of("number", "H-1041", "customer", "Grace Hopper", "total", "84.50 EUR",
                        "status", "En retard", "delayed", true),
                Map.of("number", "H-1040", "customer", "Margaret Hamilton", "total", "245.00 EUR",
                        "status", "Expédiée", "delayed", false));
        return Map.of(
                "store", Map.of("name", "Harmonia Market", "environment", "production"),
                "user", Map.of("name", "Camille", "role", "Gestionnaire"),
                "stats", List.of(
                        Map.of("label", "Commandes", "value", orders.size()),
                        Map.of("label", "En retard", "value", 1),
                        Map.of("label", "Chiffre du jour", "value", "459.40 EUR")),
                "orders", orders,
                "ordersUrl", "/dashboard/orders",
                "hasAlerts", true);
    }
}
