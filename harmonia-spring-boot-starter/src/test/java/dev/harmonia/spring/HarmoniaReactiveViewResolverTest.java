package dev.harmonia.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.render.MessageResolver;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.mock.http.server.reactive.MockServerHttpRequest;
import org.springframework.mock.http.server.reactive.MockServerHttpResponse;
import org.springframework.mock.web.server.MockServerWebExchange;
import org.springframework.web.reactive.result.view.View;
import reactor.core.publisher.Mono;

final class HarmoniaReactiveViewResolverTest {
    private static final Map<String, String> TEMPLATES = Map.of(
            "templates/home.html", "<h1>${title}</h1>",
            "templates/broken.html", "<p>start</p><p>${missing}</p>");

    private static HarmoniaReactiveViewResolver resolver(boolean streaming, int chunkSize) {
        return new HarmoniaReactiveViewResolver(
                HarmoniaTemplateEngine.fromStrings(TEMPLATES), MessageResolver.NONE, "classpath:/templates/",
                streaming, chunkSize);
    }

    private static MockServerWebExchange exchange() {
        return MockServerWebExchange.from(MockServerHttpRequest.get("/"));
    }

    private static Mono<Void> render(HarmoniaReactiveViewResolver resolver, String name, Map<String, Object> model,
            MockServerWebExchange exchange) {
        View view = resolver.resolveViewName(name, Locale.ENGLISH).block();
        assertNotNull(view);
        return view.render(model, null, exchange);
    }

    @Test
    void renders_a_view_and_resolves_asynchronous_model_attributes() {
        MockServerWebExchange exchange = exchange();

        render(resolver(false, 8192), "home", Map.of("title", Mono.just("Hello")), exchange).block();

        MockServerHttpResponse response = exchange.getResponse();
        assertEquals("<h1>Hello</h1>", response.getBodyAsString().block(Duration.ofSeconds(5)));
        assertEquals("text/html", response.getHeaders().getContentType().getType() + "/"
                + response.getHeaders().getContentType().getSubtype());
    }

    @Test
    void a_rendering_failure_writes_nothing_in_buffered_mode() {
        MockServerWebExchange exchange = exchange();

        Mono<Void> rendering = render(resolver(false, 8192), "broken", Map.of(), exchange);

        assertTrue(failed(rendering));
        assertTrue(!exchange.getResponse().isCommitted());
    }

    @Test
    void streams_the_page_in_chunks() {
        MockServerWebExchange exchange = exchange();

        render(resolver(true, 4), "home", Map.of("title", "Hello"), exchange).block();

        assertEquals("<h1>Hello</h1>", exchange.getResponse().getBodyAsString().block(Duration.ofSeconds(5)));
        assertTrue(exchange.getResponse().getBody().count().block(Duration.ofSeconds(5)) > 1);
    }

    @Test
    void a_failure_before_the_first_chunk_is_a_regular_error_in_streaming_mode() {
        MockServerWebExchange exchange = exchange();

        Mono<Void> rendering = render(resolver(true, 8192), "broken", Map.of(), exchange);

        assertTrue(failed(rendering));
        assertTrue(!exchange.getResponse().isCommitted());
    }

    @Test
    void a_failure_after_the_first_chunk_terminates_the_stream() {
        MockServerWebExchange exchange = exchange();

        Mono<Void> rendering = render(resolver(true, 4), "broken", Map.of(), exchange);

        assertTrue(failed(rendering));
        assertTrue(exchange.getResponse().isCommitted());
    }

    @Test
    void chunks_never_split_a_surrogate_pair() throws Exception {
        java.util.ArrayList<String> chunks = new java.util.ArrayList<>();
        ChunkingAppendable out = new ChunkingAppendable(2, chunks::add);

        out.append("a\uD83D");
        out.append("\uDE00b");
        out.finish();

        assertEquals("a\uD83D\uDE00b", String.join("", chunks));
        for (String chunk : chunks) {
            assertTrue(!Character.isHighSurrogate(chunk.charAt(chunk.length() - 1)));
        }
    }

    private static boolean failed(Mono<Void> rendering) {
        try {
            rendering.block(Duration.ofSeconds(5));
            return false;
        } catch (RuntimeException expected) {
            return true;
        }
    }
}
