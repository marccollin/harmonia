package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.TemplateEngine;
import java.util.Locale;
import org.springframework.core.Ordered;
import org.springframework.web.reactive.result.view.View;
import org.springframework.web.reactive.result.view.ViewResolver;
import reactor.core.publisher.Mono;

/** Resolves view names to Harmonia templates for Spring WebFlux. */
public final class HarmoniaReactiveViewResolver implements ViewResolver, Ordered {
    public static final int DEFAULT_CHUNK_SIZE = 8192;

    private final TemplateEngine engine;
    private final MessageResolver messages;
    private final String prefix;
    private final boolean streaming;
    private final int chunkSize;

    public HarmoniaReactiveViewResolver(TemplateEngine engine, MessageResolver messages, String prefix) {
        this(engine, messages, prefix, false, DEFAULT_CHUNK_SIZE);
    }

    public HarmoniaReactiveViewResolver(
            TemplateEngine engine, MessageResolver messages, String prefix, boolean streaming, int chunkSize) {
        this.engine = engine;
        this.messages = messages;
        this.prefix = TemplatePaths.normalizePrefix(prefix);
        this.streaming = streaming;
        this.chunkSize = chunkSize;
    }

    @Override
    public int getOrder() {
        return Ordered.LOWEST_PRECEDENCE - 20;
    }

    @Override
    public Mono<View> resolveViewName(String viewName, Locale locale) {
        String path = TemplatePaths.templatePath(prefix, viewName);
        return Mono.just(new HarmoniaReactiveView(engine, messages, path, locale, streaming, chunkSize));
    }
}
