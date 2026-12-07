package dev.harmonia.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.testkit.framework.FrameworkConformance;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.context.annotation.Bean;
import static org.junit.jupiter.api.Assertions.assertEquals;

@SpringBootTest(classes = SpringHarmoniaIntegrationTest.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SpringHarmoniaIntegrationTest {
    @Autowired
    private TemplateEngine engine;

    @Autowired
    private ComponentRegistry registry;

    @Autowired
    private TestRestTemplate http;

    @Test
    void rendersTheGeneratedApplicationRegistryTemplate() {
        FrameworkConformance.assertGreeting(engine.renderTemplate("views/greeting.html",
                FrameworkConformance.context("Hello Harmonia")));
        FrameworkConformance.assertGreeting(http.getForObject("/greeting", String.class));
        assertEquals(1, registry.staticTypes().types().size());
        assertEquals(
                dev.harmonia.conformance.Tier2MetadataFixture.TEMPLATE,
                registry.templateEntryPoints().get(0).templatePath());
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class Application {
        @Bean
        ComponentRegistry generatedApplicationRegistry() {
            return FrameworkConformance.applicationRegistry("views/greeting.html");
        }

        @org.springframework.web.bind.annotation.RestController
        static class GreetingController {
            private final TemplateEngine engine;

            GreetingController(TemplateEngine engine) {
                this.engine = engine;
            }

            @org.springframework.web.bind.annotation.GetMapping("/greeting")
            String greeting() {
                return engine.renderTemplate("views/greeting.html",
                        FrameworkConformance.context("Hello Harmonia"));
            }
        }
    }
}
