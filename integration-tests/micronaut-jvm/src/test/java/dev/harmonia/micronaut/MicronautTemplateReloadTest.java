package dev.harmonia.micronaut;

import dev.harmonia.micronaut.dev.HarmoniaDevMode;
import dev.harmonia.testkit.framework.FrameworkConformance;
import dev.harmonia.testkit.framework.MutableTemplateClassLoader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class MicronautTemplateReloadTest {
    @Test
    void reloadsAChangedRestartedTemplateByDigest() {
        MutableTemplateClassLoader loader = new MutableTemplateClassLoader();
        loader.put("views/reload.html", "<p>before</p>");
        HarmoniaDevMode devMode = new HarmoniaDevMode(
                FrameworkConformance.applicationRegistry("views/reload.html"), loader);
        assertTrue(devMode.renderTemplate("views/reload.html", FrameworkConformance.context("unused")).contains("before"));
        loader.put("views/reload.html", "<p>after</p>");
        assertTrue(devMode.renderTemplate("views/reload.html", FrameworkConformance.context("unused")).contains("after"));
    }
}
