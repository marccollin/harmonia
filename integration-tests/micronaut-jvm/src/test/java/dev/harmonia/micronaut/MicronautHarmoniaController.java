package dev.harmonia.micronaut;

import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.testkit.framework.FrameworkConformance;
import io.micronaut.http.MediaType;
import io.micronaut.http.annotation.Controller;
import io.micronaut.http.annotation.Get;

@Controller
public class MicronautHarmoniaController {
    private final TemplateEngine engine;

    public MicronautHarmoniaController(TemplateEngine engine) {
        this.engine = engine;
    }

    @Get(value = "/greeting", produces = MediaType.TEXT_HTML)
    String greeting() {
        return engine.renderTemplate("views/greeting.html", FrameworkConformance.context("Hello Harmonia"));
    }
}
