package dev.harmonia.micronaut;

import io.micronaut.http.client.HttpClient;
import io.micronaut.runtime.server.EmbeddedServer;
import io.micronaut.test.extensions.junit5.annotation.MicronautTest;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.registry.ComponentRegistry;

@MicronautTest(startApplication = true)
class MicronautHarmoniaIntegrationTest {
    @jakarta.inject.Inject
    EmbeddedServer server;

    @jakarta.inject.Inject
    ComponentRegistry registry;

    @Test
    void rendersTheGeneratedApplicationRegistryTemplateOverHttp() {
        try (HttpClient http = HttpClient.create(server.getURL())) {
            assertTrue(http.toBlocking().retrieve("/greeting").contains("Hello Harmonia"));
        }
        assertEquals(1, registry.staticTypes().types().size());
        assertEquals(
                dev.harmonia.conformance.Tier2MetadataFixture.TEMPLATE,
                registry.templateEntryPoints().get(0).templatePath());
    }
}
