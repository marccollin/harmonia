package dev.harmonia.samples.components;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.ServiceLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@SpringBootApplication
public class ComponentStoreSample {
    public static void main(String[] arguments) {
        SpringApplication.run(ComponentStoreSample.class, arguments);
    }

    @Bean
    ComponentRegistry generatedApplicationRegistry() {
        return ServiceLoader.load(ComponentRegistryProvider.class)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No generated Harmonia registry found"))
                .registry();
    }

    @RestController
    static class StoreController {
        private final TemplateEngine engine;
        private final MessageResolver messages;

        StoreController(TemplateEngine engine, MessageResolver messages) {
            this.engine = engine;
            this.messages = messages;
        }

        @GetMapping("/")
        String store() {
            return engine.renderTemplate("views/store.html", RenderContext.strict(storeContext()));
        }

        @GetMapping("/syntax")
        String syntax(
                Locale requestLocale,
                @RequestParam(name = "lang", required = false) String language) {
            Locale locale = language == null ? requestLocale : Locale.forLanguageTag(language);
            RenderContext context = RenderContext.strict(syntaxContext())
                    .withLocale(locale)
                    .withMessageResolver(messages);
            return engine.renderTemplate("views/syntax.html", context);
        }

        @GetMapping("/orders/{number}")
        String order(@PathVariable("number") String number) {
            Map<String, Object> order = orders().stream()
                    .filter(candidate -> candidate.get("number").equals(number))
                    .findFirst()
                    .orElseThrow();
            StringBuilder output = new StringBuilder();
            try {
                engine.renderComponent(
                        "order-row",
                        Map.of("order", order),
                        Map.of(),
                        RenderContext.strict(Map.of()),
                        output);
            } catch (java.io.IOException exception) {
                throw new IllegalStateException("Unexpected in-memory rendering failure", exception);
            }
            return output.toString();
        }

        @GetMapping("/products/{sku}")
        String product(@PathVariable("sku") String sku) {
            Product product = products().stream()
                    .filter(candidate -> candidate.sku().equals(sku))
                    .findFirst()
                    .orElseThrow();
            StringBuilder output = new StringBuilder();
            try {
                engine.renderComponent(
                        "product-card",
                        Map.of("product", product),
                        Map.of(),
                        RenderContext.strict(Map.of()),
                        output);
            } catch (java.io.IOException exception) {
                throw new IllegalStateException("Unexpected in-memory rendering failure", exception);
            }
            return output.toString();
        }
    }

    private static Map<String, Object> storeContext() {
        return Map.of(
                "user", Map.of("name", "Camille", "role", "Administratrice"),
                "navigation", List.of(
                        Map.of("id", "overview", "label", "Vue générale"),
                        Map.of("id", "orders", "label", "Commandes"),
                        Map.of("id", "catalog", "label", "Catalogue"),
                        Map.of("id", "customers", "label", "Clients")),
                "alert", Map.of(
                        "message", "Deux commandes et un produit nécessitent votre attention.",
                        "tone", "warning",
                        "dismissible", true),
                "metrics", List.of(
                        Map.of("label", "Ventes", "value", "12 480 EUR", "tone", "positive"),
                        Map.of("label", "Commandes", "value", 47, "tone", "neutral"),
                        Map.of("label", "Conversion", "value", "4,8 %", "tone", "info"),
                        Map.of("label", "Retards", "value", 2, "tone", "warning")),
                "orders", orders(),
                "products", products(),
                "activities", activities());
    }

    private static List<Product> products() {
        return List.of(
                new Product(
                        "HM-101",
                        "Console Harmonia",
                        "Tableau de bord <édition limitée> rendu avec échappement automatique.",
                        "249 EUR",
                        18,
                        "success",
                        "Disponible",
                        "/products/HM-101"),
                new Product(
                        "HM-204",
                        "Kit de composants",
                        "Bibliothèque prête à composer avec paramètres et slots validés au build.",
                        "89 EUR",
                        6,
                        "warning",
                        "Stock faible",
                        "/products/HM-204"),
                new Product(
                        "HM-310",
                        "Pack entreprise",
                        "Registres générés, rendu serveur et intégration Spring Boot.",
                        "499 EUR",
                        24,
                        "info",
                        "Nouveau",
                        "/products/HM-310"));
    }

    private static List<Activity> activities() {
        return List.of(
                new Activity("Commande H-2048 payée", "Le paiement a été confirmé.", "Il y a 3 min", "success"),
                new Activity("Stock faible", "Le kit HM-204 passe sous le seuil de 10.", "Il y a 18 min", "warning"),
                new Activity("Catalogue publié", "Trois fiches produit sont maintenant visibles.", "Il y a 1 h", "info"));
    }

    private static Map<String, Object> syntaxContext() {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put("enabled", true);
        context.put("admin", false);
        context.put("score", 82);
        context.put("threshold", 70);
        context.put("nullable", null);
        context.put("blank", "");
        context.put("profile", Map.of("name", "Camille", "role", "Administratrice"));
        context.put("items", List.of("alpha", "bêta", "gamma"));
        context.put("settings", Map.of("theme", "sombre", "locale", "fr-CA"));
        context.put("word", "Harmonia");
        context.put("runtimeProfile", new RuntimeProfile("Ada Lovelace"));
        context.put("syntax", new SyntaxShowcase("Syntaxe v1"));
        context.put("unsafeHtml", "<script>alert('non exécuté')</script>");
        context.put("trustedHtml", "<strong>HTML explicitement approuvé</strong>");
        context.put("safeUrl", "/search?q=harmonia&lang=fr");
        context.put("dangerousUrl", "javascript:alert(1)");
        return context;
    }

    private static List<Map<String, Object>> orders() {
        return List.of(
                Map.of(
                        "number", "H-2048",
                        "customer", "Ada Lovelace",
                        "total", "349.90 EUR",
                        "status", "Payée",
                        "tone", "success",
                        "delayed", false),
                Map.of(
                        "number", "H-2047",
                        "customer", "Grace Hopper",
                        "total", "89.00 EUR",
                        "status", "Action requise",
                        "tone", "danger",
                        "delayed", true),
                Map.of(
                        "number", "H-2046",
                        "customer", "Margaret Hamilton",
                        "total", "174.50 EUR",
                        "status", "Préparation",
                        "tone", "info",
                        "delayed", false));
    }
}
