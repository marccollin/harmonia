package dev.harmonia.conformance;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.core.parser.html.TemplateParseException;
import dev.harmonia.micronaut.dev.HarmoniaDevMode;
import dev.harmonia.testkit.framework.FrameworkConformance;
import dev.harmonia.testkit.framework.MutableTemplateClassLoader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class FrameworkParityTest {
    @Test
    void generatedRegistryIsTheOnlyTemplateInventoryUsedAtRuntime() {
        MutableTemplateClassLoader loader = new MutableTemplateClassLoader();
        loader.put("views/greeting.html", "<main><h1 comp:text=\"${name}\">fallback</h1></main>");
        ComponentRegistry registry = FrameworkConformance.applicationRegistry("views/greeting.html");
        String spring = new dev.harmonia.spring.dev.HarmoniaDevMode(registry, loader)
                .renderTemplate("views/greeting.html", FrameworkConformance.context("Hello Harmonia"));
        String quarkus = new dev.harmonia.quarkus.runtime.HarmoniaDevMode(registry, loader)
                .renderTemplate("views/greeting.html", FrameworkConformance.context("Hello Harmonia"));
        String micronaut = new HarmoniaDevMode(registry, loader)
                .renderTemplate("views/greeting.html", FrameworkConformance.context("Hello Harmonia"));
        assertEquals("<main><h1>Hello Harmonia</h1></main>", spring);
        assertEquals(spring, quarkus);
        assertEquals(spring, micronaut);
    }

    @Test
    void adaptersReportTheSameSourceDiagnosticCode() {
        MutableTemplateClassLoader loader = new MutableTemplateClassLoader();
        loader.put("views/invalid.html", "<comp:card/>");
        ComponentRegistry registry = FrameworkConformance.applicationRegistry("views/invalid.html");
        dev.harmonia.core.diagnostic.DiagnosticCode spring = assertThrows(TemplateParseException.class,
                () -> new dev.harmonia.spring.dev.HarmoniaDevMode(registry, loader).currentEngine()).code();
        dev.harmonia.core.diagnostic.DiagnosticCode quarkus = assertThrows(TemplateParseException.class,
                () -> new dev.harmonia.quarkus.runtime.HarmoniaDevMode(registry, loader).currentEngine()).code();
        dev.harmonia.core.diagnostic.DiagnosticCode micronaut = assertThrows(TemplateParseException.class,
                () -> new HarmoniaDevMode(registry, loader).currentEngine()).code();
        assertEquals(spring, quarkus);
        assertEquals(spring, micronaut);
    }
}
