package dev.harmonia.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.testkit.framework.FrameworkConformance;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Bean;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;

@SpringBootTest(classes = SpringWebFluxStreamingIntegrationTest.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {"spring.harmonia.streaming=true", "spring.harmonia.chunk-size=8"})
class SpringWebFluxStreamingIntegrationTest {
    @Autowired
    private Environment environment;

    @Test
    void streams_the_page_in_chunks() {
        // Built by hand: the WebTestClient bean is not provided by default in Spring Boot 4.
        WebTestClient http = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + environment.getProperty("local.server.port")).build();
        String body = http.get().uri("/greeting").exchange()
                .expectStatus().isOk()
                .expectBody(String.class).returnResult().getResponseBody();

        FrameworkConformance.assertGreeting(body);
    }

    @SpringBootConfiguration
    @EnableAutoConfiguration
    static class Application {
        @Bean
        ComponentRegistry generatedApplicationRegistry() {
            return FrameworkConformance.applicationRegistry("views/greeting.html");
        }

        @Controller
        static class GreetingController {
            @GetMapping("/greeting")
            String greeting(Model model) {
                model.addAttribute("name", "Hello Harmonia");
                return "views/greeting.html";
            }
        }
    }
}
