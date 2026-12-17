package dev.harmonia.benchmarks.spring;

import java.io.IOException;
import java.lang.management.ManagementFactory;
import java.lang.management.MemoryUsage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.concurrent.atomic.LongAdder;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

@Component
@ConditionalOnProperty(name = "benchmark.memory.enabled", havingValue = "true")
public class BenchmarkMemoryMetrics {
    private final com.sun.management.ThreadMXBean threads;
    private volatile Session session;

    public BenchmarkMemoryMetrics() {
        var bean = ManagementFactory.getThreadMXBean();
        if (bean instanceof com.sun.management.ThreadMXBean allocationBean
                && allocationBean.isThreadAllocatedMemorySupported()) {
            allocationBean.setThreadAllocatedMemoryEnabled(true);
            threads = allocationBean;
        } else {
            threads = null;
        }
    }

    public synchronized Snapshot start(String engine) {
        if (!Set.of("harmonia", "harmonia-interpreted", "harmonia-writer", "thymeleaf", "jte", "thim").contains(engine)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unknown engine");
        }
        if (session != null) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "A measurement is already active");
        }
        session = new Session(engine);
        return snapshot(session, true);
    }

    public synchronized Snapshot stop() {
        Session finished = session;
        session = null;
        return snapshot(finished, false);
    }

    public Snapshot sample() {
        Session current = session;
        return snapshot(current, current != null);
    }

    Measurement beginRequest(String path) {
        Session current = session;
        if (current == null || !path.equals("/benchmark/" + current.engine)) {
            return null;
        }
        return new Measurement(current, allocatedBytes());
    }

    void endRequest(Measurement measurement) {
        if (measurement == null) return;
        long after = allocatedBytes();
        if (measurement.before >= 0 && after >= measurement.before) {
            measurement.session.bytes.add(after - measurement.before);
            measurement.session.allocationRequests.increment();
        }
        measurement.session.requests.increment();
    }

    @SuppressWarnings("deprecation")
    private long allocatedBytes() {
        return threads == null ? -1 : threads.getThreadAllocatedBytes(Thread.currentThread().getId());
    }

    private Snapshot snapshot(Session current, boolean measuring) {
        var memory = ManagementFactory.getMemoryMXBean();
        MemoryUsage heap = memory.getHeapMemoryUsage();
        long collections = 0;
        long collectionMillis = 0;
        for (var collector : ManagementFactory.getGarbageCollectorMXBeans()) {
            collections += Math.max(0, collector.getCollectionCount());
            collectionMillis += Math.max(0, collector.getCollectionTime());
        }
        SessionStats stats = current == null ? null : new SessionStats(
                current.engine, current.requests.sum(), current.allocationRequests.sum(), current.bytes.sum());
        return new Snapshot(heap.getUsed(), heap.getCommitted(), heap.getMax(),
                memory.getNonHeapMemoryUsage().getUsed(), residentSetBytes(), collections, collectionMillis,
                threads != null, measuring, stats);
    }

    private static Long residentSetBytes() {
        try {
            for (String line : Files.readAllLines(Path.of("/proc/self/status"))) {
                if (line.startsWith("VmRSS:")) {
                    return Long.parseLong(line.substring(6).trim().split("\\s+")[0]) * 1024;
                }
            }
        } catch (IOException | NumberFormatException ignored) {
            // RSS is optional: /proc is available on Linux, but not every platform.
        }
        return null;
    }

    static final class Session {
        private final String engine;
        private final LongAdder requests = new LongAdder();
        private final LongAdder allocationRequests = new LongAdder();
        private final LongAdder bytes = new LongAdder();

        private Session(String engine) {
            this.engine = engine;
        }
    }

    record Measurement(Session session, long before) {
    }

    public record SessionStats(String engine, long completedRequests, long allocationRequests, long allocatedBytes) {
    }

    public record Snapshot(long heapUsedBytes, long heapCommittedBytes, long heapMaxBytes,
                           long nonHeapUsedBytes, Long residentSetBytes, long gcCollections, long gcTimeMillis,
                           boolean allocationSupported, boolean measuring, SessionStats session) {
    }
}
