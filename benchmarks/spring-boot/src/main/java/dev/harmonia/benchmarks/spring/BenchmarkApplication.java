package dev.harmonia.benchmarks.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import gg.jte.ContentType;
import gg.jte.TemplateEngine;
import java.util.ServiceLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;

@SpringBootApplication
public class BenchmarkApplication {
    public static void main(String[] arguments) {
        SpringApplication.run(BenchmarkApplication.class, arguments);
    }

    @Bean
    ComponentRegistry benchmarkRegistry() {
        return ServiceLoader.load(ComponentRegistryProvider.class)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing generated Harmonia registry"))
                .registry();
    }

    @Bean
    TemplateEngine jteEngine() {
        return TemplateEngine.createPrecompiled(ContentType.Html);
    }
}
