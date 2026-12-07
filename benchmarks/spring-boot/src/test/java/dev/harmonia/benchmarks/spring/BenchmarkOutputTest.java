package dev.harmonia.benchmarks.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT)
class BenchmarkOutputTest {
    @Autowired
    private TestRestTemplate client;

    @ParameterizedTest
    @ValueSource(ints = {20, 200, 1000})
    void enginesRenderEquivalentEscapedHtml(int rows) {
        String expected = null;
        for (String engine : BenchmarkEngines.all()) {
            ResponseEntity<String> response = client.getForEntity(
                    "/benchmark/" + engine + "?rows=" + rows, String.class);
            assertEquals(HttpStatus.OK, response.getStatusCode(), engine);
            assertTrue(response.getHeaders().getContentType().toString().startsWith("text/html"), engine);
            Document document = Jsoup.parse(response.getBody());
            assertEquals("Orders & deliveries", document.title(), engine);
            assertEquals(rows, document.select("tbody tr").size(), engine);
            assertEquals("H-1000", document.selectFirst("tbody tr").attr("data-order"), engine);
            assertEquals("Camille & Ada <team>", document.selectFirst("tbody tr td:nth-child(2)").text(), engine);
            assertFalse(document.select("team").size() > 0, engine);
            assertEquals((rows + 2) / 3, document.select("tbody strong").size(), engine);
            // Compare parsed HTML, allowing indentation and entity encoding differences.
            document.select("*").forEach(element -> element.textNodes().stream()
                    .filter(node -> node.isBlank()).toList().forEach(node -> node.remove()));
            String normalized = document.outerHtml();
            if (expected == null) {
                expected = normalized;
            } else {
                assertEquals(expected, normalized, engine);
            }
        }
    }

    @ParameterizedTest
    @MethodSource("dev.harmonia.benchmarks.spring.BenchmarkEngines#arguments")
    void rejectsUnsupportedWorkloads(String engine) {
        assertEquals(HttpStatus.BAD_REQUEST,
                client.getForEntity("/benchmark/" + engine + "?rows=21", String.class).getStatusCode());
    }
}
