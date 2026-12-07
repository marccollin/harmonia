package dev.harmonia.quarkus;

import io.quarkus.test.junit.QuarkusTest;
import org.junit.jupiter.api.Test;

import static io.restassured.RestAssured.get;
import static org.hamcrest.CoreMatchers.containsString;
import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.registry.ComponentRegistry;
import jakarta.inject.Inject;

@QuarkusTest
class QuarkusHarmoniaIntegrationTest {
    @Inject
    ComponentRegistry registry;

    @Test
    void rendersTheGeneratedApplicationRegistryTemplateOverHttp() {
        get("/greeting").then().statusCode(200).body(containsString("Hello Harmonia"));
        assertEquals(1, registry.staticTypes().types().size());
        assertEquals(
                dev.harmonia.conformance.Tier2MetadataFixture.TEMPLATE,
                registry.templateEntryPoints().get(0).templatePath());
    }
}
