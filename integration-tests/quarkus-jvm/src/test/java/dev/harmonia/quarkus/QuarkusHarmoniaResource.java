package dev.harmonia.quarkus;

import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.testkit.framework.FrameworkConformance;
import jakarta.inject.Inject;
import jakarta.ws.rs.GET;
import jakarta.ws.rs.Path;
import jakarta.ws.rs.Produces;
import jakarta.ws.rs.core.MediaType;

@Path("/greeting")
public class QuarkusHarmoniaResource {
    @Inject
    TemplateEngine engine;

    @GET
    @Produces(MediaType.TEXT_HTML)
    public String greeting() {
        return engine.renderTemplate("views/greeting.html", FrameworkConformance.context("Hello Harmonia"));
    }
}
