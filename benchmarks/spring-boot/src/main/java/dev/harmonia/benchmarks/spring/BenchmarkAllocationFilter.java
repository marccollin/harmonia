package dev.harmonia.benchmarks.spring;

import jakarta.servlet.FilterChain;
import jakarta.servlet.ServletException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.filter.OncePerRequestFilter;

@Component
@ConditionalOnProperty(name = "benchmark.memory.enabled", havingValue = "true")
public class BenchmarkAllocationFilter extends OncePerRequestFilter {
    private final BenchmarkMemoryMetrics metrics;

    public BenchmarkAllocationFilter(BenchmarkMemoryMetrics metrics) {
        this.metrics = metrics;
    }

    @Override
    protected void doFilterInternal(HttpServletRequest request, HttpServletResponse response, FilterChain chain)
            throws ServletException, IOException {
        var measurement = metrics.beginRequest(request.getServletPath());
        try {
            chain.doFilter(request, response);
        } finally {
            metrics.endRequest(measurement);
        }
    }
}
