package dev.harmonia.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import dev.harmonia.api.access.ModelAccessorRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.registry.RegistryVersion;
import dev.harmonia.api.render.TemplateEngine;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

final class HarmoniaAutoConfigurationTest {
    private final ApplicationContextRunner runner =
            new ApplicationContextRunner().withConfiguration(AutoConfigurations.of(HarmoniaAutoConfiguration.class));

    @Test
    void registers_the_generated_registry_and_engine_without_user_configuration() {
        runner.run(context -> {
            assertNotNull(context.getBean(ComponentRegistry.class));
            assertNotNull(context.getBean(TemplateEngine.class));
        });
    }

    @Test
    void keeps_an_application_defined_registry() {
        runner.withUserConfiguration(CustomRegistryConfiguration.class).run(context -> {
            assertSame(CustomRegistryConfiguration.REGISTRY, context.getBean(ComponentRegistry.class));
        });
    }

    @Test
    void registers_the_reactive_view_resolver_only_in_reactive_web_applications() {
        new org.springframework.boot.test.context.runner.ReactiveWebApplicationContextRunner()
                .withConfiguration(AutoConfigurations.of(
                        HarmoniaAutoConfiguration.class, HarmoniaWebFluxAutoConfiguration.class))
                .run(context -> assertNotNull(context.getBean(HarmoniaReactiveViewResolver.class)));

        runner.withConfiguration(AutoConfigurations.of(HarmoniaWebFluxAutoConfiguration.class))
                .run(context -> assertEquals(0, context.getBeansOfType(HarmoniaReactiveViewResolver.class).size()));
    }

    @Configuration(proxyBeanMethods = false)
    static class CustomRegistryConfiguration {
        static final ComponentRegistry REGISTRY = new TestRegistry("custom");

        @Bean
        ComponentRegistry customRegistry() {
            return REGISTRY;
        }
    }

    public static final class TestRegistryProvider implements ComponentRegistryProvider {
        @Override
        public ComponentRegistry registry() {
            return new TestRegistry("generated");
        }
    }

    private record TestRegistry(String moduleId) implements ComponentRegistry {
        @Override public RegistryVersion version() { return new RegistryVersion(1, 0); }
        @Override public List<ComponentContract> components() { return List.of(); }
        @Override public ModelAccessorRegistry accessors() { return type -> Optional.empty(); }
        @Override public List<String> templateResources() { return List.of(); }
    }
}
