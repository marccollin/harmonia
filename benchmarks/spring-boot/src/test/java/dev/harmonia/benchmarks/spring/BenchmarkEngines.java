package dev.harmonia.benchmarks.spring;

import java.util.List;
import java.util.stream.Stream;

final class BenchmarkEngines {
    private BenchmarkEngines() {
    }

    static List<String> all() {
        return Boolean.getBoolean("benchmark.thim.enabled")
                ? List.of("harmonia", "harmonia-interpreted", "thymeleaf", "jte", "thim")
                : List.of("harmonia", "harmonia-interpreted", "thymeleaf", "jte");
    }

    static Stream<String> arguments() {
        return all().stream();
    }
}
