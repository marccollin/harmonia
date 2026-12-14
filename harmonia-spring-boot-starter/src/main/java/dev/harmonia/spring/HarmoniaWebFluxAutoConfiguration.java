package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.TemplateEngine;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/** Registers the WebFlux view resolver in reactive web applications. */
@AutoConfiguration(after = HarmoniaAutoConfiguration.class)
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.REACTIVE)
@ConditionalOnProperty(prefix = "harmonia", name = "enabled", havingValue = "true", matchIfMissing = true)
public class HarmoniaWebFluxAutoConfiguration {
    @Bean
    @ConditionalOnBean(TemplateEngine.class)
    @ConditionalOnMissingBean(HarmoniaReactiveViewResolver.class)
    HarmoniaReactiveViewResolver harmoniaReactiveViewResolver(
            TemplateEngine engine, MessageResolver messageResolver, HarmoniaViewProperties viewProperties) {
        return new HarmoniaReactiveViewResolver(
                engine, messageResolver, viewProperties.getPrefix(), viewProperties.isStreaming(),
                viewProperties.getChunkSize());
    }
}
