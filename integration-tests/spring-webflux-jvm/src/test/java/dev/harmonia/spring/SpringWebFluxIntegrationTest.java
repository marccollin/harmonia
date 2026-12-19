package dev.harmonia.spring;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertThrows;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.testkit.framework.FrameworkConformance;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.SpringBootConfiguration;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Controller;
import org.springframework.test.web.reactive.server.WebTestClient;
import org.springframework.ui.Model;
import org.springframework.web.bind.annotation.GetMapping;
import reactor.core.publisher.Mono;

@SpringBootTest(classes = SpringWebFluxIntegrationTest.Application.class,
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class SpringWebFluxIntegrationTest {
    @Autowired
    private ApplicationContext context;

    @Autowired
    private Environment environment;

    @Test
    void spring_boot_detects_a_reactive_application_without_the_servlet_stack() {
        // The context class moved packages between Spring Boot 3 and 4, so it is matched by name.
        assertTrue(context.getClass().getName().contains("Reactive"), context.getClass().getName());
        assertThrows(ClassNotFoundException.class,
                () -> Class.forName("org.springframework.web.servlet.DispatcherServlet"));
        assertThrows(ClassNotFoundException.class, () -> Class.forName("jakarta.servlet.http.HttpServletResponse"));
    }

    @Test
    void renders_a_view_with_an_asynchronous_model_attribute() {
        WebTestClient http = WebTestClient.bindToServer()
                .baseUrl("http://localhost:" + environment.getProperty("local.server.port")).build();
        String body = http.get().uri("/greeting").exchange()
                .expectStatus().isOk()
                .expectHeader().contentTypeCompatibleWith("text/html")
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
            Mono<String> greeting(Model model) {
                model.addAttribute("name", Mono.just("Hello Harmonia"));
                return Mono.just("views/greeting.html");
            }
        }
    }
}
