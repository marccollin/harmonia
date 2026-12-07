package dev.harmonia.samples.quarkus;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import jakarta.inject.Inject;
import jakarta.inject.Singleton;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;
import java.util.List;
import java.util.Map;

@Path("/")
public class QuarkusSample {
    @Inject
    TemplateEngine engine;

    @GET
    @Produces(MediaType.TEXT_HTML)
    public String dashboard() {
        return engine.renderTemplate(
                "views/dashboard.html",
                dev.harmonia.api.render.RenderContext.strict(dashboardContext()));
    }

    @GET
    @Path("dashboard/orders")
    @Produces(MediaType.TEXT_HTML)
    public String orders() {
        return engine.renderTemplate(
                "views/orders.html",
                dev.harmonia.api.render.RenderContext.strict(dashboardContext()));
    }

    @Singleton
    static class Registry {
        @jakarta.enterprise.inject.Produces
        @Singleton
        ComponentRegistry generatedApplicationRegistry() {
            return GeneratedApplicationRegistry.INSTANCE;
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
