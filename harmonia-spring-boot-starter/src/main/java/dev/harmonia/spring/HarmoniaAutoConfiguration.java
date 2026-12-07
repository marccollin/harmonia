package dev.harmonia.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.spring.dev.HarmoniaDevMode;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ImportRuntimeHints;
import org.springframework.context.MessageSource;
import org.springframework.web.servlet.ViewResolver;

@AutoConfiguration
@ConditionalOnClass(TemplateEngine.class)
@ConditionalOnProperty(prefix = "harmonia", name = "enabled", havingValue = "true", matchIfMissing = true)
@EnableConfigurationProperties({HarmoniaProperties.class, HarmoniaViewProperties.class})
@ImportRuntimeHints(dev.harmonia.spring.aot.HarmoniaRuntimeHints.class)
public class HarmoniaAutoConfiguration {
    @Bean
    @ConditionalOnBean(ComponentRegistry.class)
    @ConditionalOnMissingBean(TemplateEngine.class)
    TemplateEngine harmoniaTemplateEngine(ComponentRegistry applicationRegistry, HarmoniaProperties properties) {
        HarmoniaDevMode devMode = new HarmoniaDevMode(applicationRegistry,
                Thread.currentThread().getContextClassLoader());
        return properties.isDevelopment() ? devMode : devMode.currentEngine();
    }

    @Bean
    @ConditionalOnBean(TemplateEngine.class)
    @ConditionalOnMissingBean
    HarmoniaFragmentRenderer harmoniaFragmentRenderer(TemplateEngine engine) {
        return new HarmoniaFragmentRenderer(engine);
    }

    @Bean
    @ConditionalOnMissingBean(MessageResolver.class)
    MessageResolver harmoniaMessageResolver(MessageSource messageSource) {
        return new SpringMessageResolver(messageSource);
    }

    @Bean
    @ConditionalOnBean(TemplateEngine.class)
    @ConditionalOnMissingBean(ViewResolver.class)
    HarmoniaViewResolver harmoniaViewResolver(
            TemplateEngine engine, MessageResolver messageResolver, HarmoniaViewProperties viewProperties) {
        return new HarmoniaViewResolver(engine, messageResolver, viewProperties.getPrefix());
    }
}
