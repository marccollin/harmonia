package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.TemplateEngine;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;

/** Registers the Spring MVC view resolver when Spring MVC is on the classpath. */
@AutoConfiguration(after = HarmoniaAutoConfiguration.class)
@ConditionalOnClass(name = {"org.springframework.web.servlet.ViewResolver", "jakarta.servlet.http.HttpServletResponse"})
@ConditionalOnProperty(prefix = "harmonia", name = "enabled", havingValue = "true", matchIfMissing = true)
public class HarmoniaWebMvcAutoConfiguration {
    @Bean
    @ConditionalOnBean(TemplateEngine.class)
    @ConditionalOnMissingBean(HarmoniaViewResolver.class)
    HarmoniaViewResolver harmoniaViewResolver(
            TemplateEngine engine, MessageResolver messageResolver, HarmoniaViewProperties viewProperties) {
        return new HarmoniaViewResolver(engine, messageResolver, viewProperties.getPrefix());
    }
}
