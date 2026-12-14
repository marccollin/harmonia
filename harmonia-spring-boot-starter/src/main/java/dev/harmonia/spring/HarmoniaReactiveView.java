package dev.harmonia.spring;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.http.server.reactive.ServerHttpResponse;
import org.springframework.web.reactive.result.view.AbstractView;
import org.springframework.web.server.ServerWebExchange;
import reactor.core.publisher.Flux;
import reactor.core.publisher.FluxSink;
import reactor.core.publisher.Mono;
import reactor.core.scheduler.Schedulers;

/**
 * Renders a Harmonia template for a WebFlux response.
 *
 * <p>Asynchronous model attributes ({@code Mono}, {@code Flux}, {@code CompletionStage}) are resolved by
 * {@link AbstractView} before rendering. Rendering itself is synchronous and runs on a bounded elastic
 * thread so the event loop is never blocked.
 *
 * <p>By default the whole page is rendered before anything is written, so a rendering failure produces a
 * regular error response. In streaming mode the page is written in chunks; a failure before the first chunk
 * is still a regular error, while a failure afterwards terminates the response stream.
 */
final class HarmoniaReactiveView extends AbstractView {
    private static final MediaType HTML_UTF8 = new MediaType("text", "html", StandardCharsets.UTF_8);

    private final TemplateEngine engine;
    private final MessageResolver messages;
    private final String name;
    private final Locale locale;
    private final boolean streaming;
    private final int chunkSize;

    HarmoniaReactiveView(
            TemplateEngine engine, MessageResolver messages, String name, Locale locale, boolean streaming,
            int chunkSize) {
        this.engine = engine;
        this.messages = messages;
        this.name = name;
        this.locale = locale;
        this.streaming = streaming;
        this.chunkSize = chunkSize;
        setSupportedMediaTypes(List.of(HTML_UTF8));
    }

    @Override
    protected Mono<Void> renderInternal(
            Map<String, Object> renderAttributes, MediaType contentType, ServerWebExchange exchange) {
        RenderContext context = RenderContext.strict(new LinkedHashMap<>(renderAttributes))
                .withLocale(locale)
                .withMessageResolver(messages);
        ServerHttpResponse response = exchange.getResponse();
        response.getHeaders().setContentType(HTML_UTF8);
        Flux<String> chunks = streaming ? streamed(context) : buffered(context);
        return response.writeWith(chunks.map(chunk -> response.bufferFactory().wrap(chunk.getBytes(StandardCharsets.UTF_8))));
    }

    private Flux<String> buffered(RenderContext context) {
        return Mono.fromCallable(() -> {
                    StringBuilder page = new StringBuilder();
                    engine.renderTemplate(name, context, page);
                    return page.toString();
                })
                .subscribeOn(Schedulers.boundedElastic())
                .flux();
    }

    private Flux<String> streamed(RenderContext context) {
        return Flux.<String>create(sink -> render(context, sink))
                .subscribeOn(Schedulers.boundedElastic());
    }

    private void render(RenderContext context, FluxSink<String> sink) {
        ChunkingAppendable output = new ChunkingAppendable(chunkSize, chunk -> {
            if (sink.isCancelled()) {
                throw new IOException("Client disconnected");
            }
            sink.next(chunk);
        });
        try {
            engine.renderTemplate(name, context, output);
            output.finish();
            sink.complete();
        } catch (Exception e) {
            sink.error(e);
        }
    }
}
