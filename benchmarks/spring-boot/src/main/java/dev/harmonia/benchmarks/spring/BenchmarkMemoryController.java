package dev.harmonia.benchmarks.spring;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@RestController
@ConditionalOnProperty(name = "benchmark.memory.enabled", havingValue = "true")
public class BenchmarkMemoryController {
    private final BenchmarkMemoryMetrics metrics;

    public BenchmarkMemoryController(BenchmarkMemoryMetrics metrics) {
        this.metrics = metrics;
    }

    @GetMapping("/benchmark/metrics")
    public BenchmarkMemoryMetrics.Snapshot sample() {
        return metrics.sample();
    }

    @PostMapping("/benchmark/metrics/start")
    public BenchmarkMemoryMetrics.Snapshot start(@RequestParam(name = "engine") String engine) {
        return metrics.start(engine);
    }

    @PostMapping("/benchmark/metrics/stop")
    public BenchmarkMemoryMetrics.Snapshot stop() {
        return metrics.stop();
    }
}
