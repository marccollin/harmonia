package dev.harmonia.quarkus;

import dev.harmonia.quarkus.runtime.HarmoniaDevMode;
import dev.harmonia.testkit.framework.FrameworkConformance;
import dev.harmonia.testkit.framework.MutableTemplateClassLoader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;

class QuarkusTemplateReloadTest {
    @Test
    void reloadsAChangedWatchedTemplateByDigest() {
        MutableTemplateClassLoader loader = new MutableTemplateClassLoader();
        loader.put("views/reload.html", "<p>before</p>");
        HarmoniaDevMode devMode = new HarmoniaDevMode(
                FrameworkConformance.applicationRegistry("views/reload.html"), loader);
        assertTrue(devMode.renderTemplate("views/reload.html", FrameworkConformance.context("unused")).contains("before"));
        loader.put("views/reload.html", "<p>after</p>");
        assertTrue(devMode.renderTemplate("views/reload.html", FrameworkConformance.context("unused")).contains("after"));
    }
}
