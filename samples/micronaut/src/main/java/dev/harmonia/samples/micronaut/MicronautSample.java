package dev.harmonia.samples.micronaut;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import io.micronaut.context.annotation.Bean;
import io.micronaut.context.annotation.Factory;
import io.micronaut.runtime.Micronaut;
import io.micronaut.http.MediaType;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;
import jakarta.inject.Singleton;
import java.util.List;
import java.util.Map;

public class MicronautSample {
    public static void main(String[] arguments) {
        Micronaut.run(MicronautSample.class, arguments);
    }

    @Factory
    static class Registry {
        @Bean
        @Singleton
        ComponentRegistry generatedApplicationRegistry() {
            return GeneratedApplicationRegistry.INSTANCE;
        }
    }

    @Controller("/")
    static class DashboardController {
        private final TemplateEngine engine;

        DashboardController(TemplateEngine engine) {
            this.engine = engine;
        }

        @Get(produces = MediaType.TEXT_HTML)
        String dashboard() {
            return engine.renderTemplate(
                    "views/dashboard.html",
                    dev.harmonia.api.render.RenderContext.strict(dashboardContext()));
        }

        @Get(uri = "/dashboard/orders", produces = MediaType.TEXT_HTML)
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
