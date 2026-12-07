package dev.harmonia.benchmarks.spring;

import dev.harmonia.benchmarks.thim.OrdersPage;
import dev.harmonia.benchmarks.thim.generated.BenchmarkTemplates;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;
import java.util.stream.Stream;
import no.beint.thim.HtmlOutput;
import no.beint.thim.RenderContext;
import no.beint.thim.TemplateSet;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

@RestController
public class ThimBenchmarkController {
    private final TemplateSet templates = new BenchmarkTemplates();
    private final Map<Integer, OrdersPage> pages;

    public ThimBenchmarkController(BenchmarkController fixtures) {
        pages = Stream.of(20, 200, 1000).collect(Collectors.toUnmodifiableMap(
                rows -> rows,
                rows -> {
                    BenchmarkPage page = fixtures.selectedPage(rows);
                    return new OrdersPage(page.title(), page.orders().stream()
                            .map(order -> new OrdersPage.Order(
                                    order.number(), order.customer(), order.total(), order.delayed(), order.status()))
                            .toList());
                }));
    }

    @GetMapping(value = "/benchmark/thim", produces = "text/html;charset=UTF-8")
    public String thim(@RequestParam(name = "rows", defaultValue = "20") int rows) throws IOException {
        OrdersPage page = pages.get(rows);
        if (page == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "rows must be 20, 200, or 1000");
        }
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        HtmlOutput output = new HtmlOutput(bytes);
        templates.render(page, new RenderContext(Locale.ROOT, ""), output);
        output.flush();
        return bytes.toString(StandardCharsets.UTF_8);
    }
}
