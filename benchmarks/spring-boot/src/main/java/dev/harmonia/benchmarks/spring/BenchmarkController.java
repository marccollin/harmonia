package dev.harmonia.benchmarks.spring;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.core.HarmoniaTemplateEngine;
import dev.harmonia.core.RegistryTemplateLoader;
import dev.harmonia.core.render.BufferedAppendable;
import gg.jte.output.StringOutput;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.IntStream;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;
import org.thymeleaf.context.Context;
import org.thymeleaf.spring6.SpringTemplateEngine;

@RestController
public class BenchmarkController {
    private final TemplateEngine harmonia;
    private final TemplateEngine harmoniaInterpreted;
    private final SpringTemplateEngine thymeleaf;
    private final gg.jte.TemplateEngine jte;
    private final Map<Integer, BenchmarkPage> pages;

    public BenchmarkController(TemplateEngine harmonia, ComponentRegistry registry,
            SpringTemplateEngine thymeleaf, gg.jte.TemplateEngine jte) {
        this.harmonia = harmonia;
        this.harmoniaInterpreted = new HarmoniaTemplateEngine(
                RegistryTemplateLoader.load(registry, BenchmarkController.class.getClassLoader()), registry, false);
        this.thymeleaf = thymeleaf;
        this.jte = jte;
        pages = Map.of(20, page(20), 200, page(200), 1000, page(1000));
    }

    @GetMapping(value = "/benchmark/harmonia", produces = "text/html;charset=UTF-8")
    public String harmonia(@RequestParam(name = "rows", defaultValue = "20") int rows) {
        BenchmarkPage page = selectedPage(rows);
        return harmonia.renderTemplate("orders.html",
                RenderContext.strict(Map.of("title", page.title(), "orders", page.orders())));
    }

    /** The same template rendered by the runtime interpreter instead of the build-time generated renderer. */
    @GetMapping(value = "/benchmark/harmonia-interpreted", produces = "text/html;charset=UTF-8")
    public String harmoniaInterpreted(@RequestParam(name = "rows", defaultValue = "20") int rows) {
        BenchmarkPage page = selectedPage(rows);
        return harmoniaInterpreted.renderTemplate("orders.html",
                RenderContext.strict(Map.of("title", page.title(), "orders", page.orders())));
    }

    /** Renders straight into the servlet writer, as the Spring view resolver does. */
    @GetMapping(value = "/benchmark/harmonia-writer", produces = "text/html;charset=UTF-8")
    public void harmoniaWriter(@RequestParam(name = "rows", defaultValue = "20") int rows,
            HttpServletResponse response) throws IOException {
        BenchmarkPage page = selectedPage(rows);
        response.setContentType("text/html;charset=UTF-8");
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        BufferedAppendable output = new BufferedAppendable(response.getWriter());
        try {
            harmonia.renderTemplate("orders.html",
                    RenderContext.strict(Map.of("title", page.title(), "orders", page.orders())), output);
        } finally {
            output.flush();
        }
    }

    @GetMapping(value = "/benchmark/thymeleaf", produces = "text/html;charset=UTF-8")
    public String thymeleaf(@RequestParam(name = "rows", defaultValue = "20") int rows) {
        BenchmarkPage page = selectedPage(rows);
        Context context = new Context(Locale.ROOT, Map.of("title", page.title(), "orders", page.orders()));
        return thymeleaf.process("orders", context);
    }

    @GetMapping(value = "/benchmark/jte", produces = "text/html;charset=UTF-8")
    public String jte(@RequestParam(name = "rows", defaultValue = "20") int rows) {
        StringOutput output = new StringOutput();
        jte.render("orders.jte", Map.of("page", selectedPage(rows)), output);
        return output.toString();
    }

    BenchmarkPage selectedPage(int rows) {
        BenchmarkPage page = pages.get(rows);
        if (page == null) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "rows must be 20, 200, or 1000");
        }
        return page;
    }

    private static BenchmarkPage page(int rows) {
        List<BenchmarkPage.Order> orders = IntStream.range(0, rows)
                .mapToObj(index -> new BenchmarkPage.Order(
                        "H-" + (1000 + index),
                        index % 2 == 0 ? "Camille & Ada <team>" : "Grace \"Hopper\"",
                        "129.90 EUR",
                        index % 3 == 0,
                        index % 3 == 0 ? "Delayed" : "Ready"))
                .toList();
        return new BenchmarkPage("Orders & deliveries", orders);
    }
}
