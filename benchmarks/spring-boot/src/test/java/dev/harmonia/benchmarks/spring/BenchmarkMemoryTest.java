package dev.harmonia.benchmarks.spring;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.http.HttpStatus;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = "benchmark.memory.enabled=true")
class BenchmarkMemoryTest {
    @Autowired
    private TestRestTemplate client;

    @ParameterizedTest
    @MethodSource("dev.harmonia.benchmarks.spring.BenchmarkEngines#arguments")
    void measuresOnlyRequestsForSelectedEngineAndResetsBetweenTrials(String engine) {
        var started = client.postForEntity("/benchmark/metrics/start?engine=" + engine, null, JsonNode.class);
        assertEquals(HttpStatus.OK, started.getStatusCode());
        JsonNode baseline = started.getBody();
        assertTrue(baseline.get("measuring").asBoolean());
        assertEquals(0, baseline.path("session").path("completedRequests").asLong());
        assertEquals(HttpStatus.CONFLICT,
                client.postForEntity("/benchmark/metrics/start?engine=" + engine, null, String.class).getStatusCode());
        for (String candidate : BenchmarkEngines.all()) {
            assertEquals(HttpStatus.OK,
                    client.getForEntity("/benchmark/" + candidate, String.class).getStatusCode());
        }
        var sampled = client.getForObject("/benchmark/metrics", JsonNode.class);
        assertTrue(sampled.get("heapUsedBytes").asLong() > 0);
        assertTrue(sampled.get("heapCommittedBytes").asLong() >= sampled.get("heapUsedBytes").asLong());
        assertTrue(sampled.get("nonHeapUsedBytes").asLong() > 0);
        if (!sampled.get("residentSetBytes").isNull()) {
            assertTrue(sampled.get("residentSetBytes").asLong() > 0);
        }
        JsonNode stopped = client.postForObject("/benchmark/metrics/stop", null, JsonNode.class);
        assertFalse(stopped.get("measuring").asBoolean());
        assertEquals(engine, stopped.path("session").path("engine").asText());
        assertEquals(1, stopped.path("session").path("completedRequests").asLong());
        if (stopped.get("allocationSupported").asBoolean()) {
            assertEquals(1, stopped.path("session").path("allocationRequests").asLong());
            assertTrue(stopped.path("session").path("allocatedBytes").asLong() > 0);
        }
        assertTrue(stopped.get("gcCollections").asLong() >= baseline.get("gcCollections").asLong());
        assertTrue(stopped.get("gcTimeMillis").asLong() >= baseline.get("gcTimeMillis").asLong());
        client.getForEntity("/benchmark/" + engine, String.class);
        assertTrue(client.getForObject("/benchmark/metrics", JsonNode.class).get("session").isNull());
    }
}
