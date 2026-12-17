import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.time.Duration;
import java.time.ZoneOffset;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;

/**
 * Runs sequential, warmed HTTP trials against the Spring Boot benchmark app.
 *
 * <p>Usage: {@code java benchmarks/spring-boot/scripts/Benchmark.java [options]} (see {@code --help}).
 */
public final class Benchmark {
    private static final List<String> ALL_ENGINES = List.of("harmonia", "harmonia-interpreted", "harmonia-writer", "thymeleaf", "jte", "thim");
    private static final String MARKER = "BENCHMARK_JSON ";

    private String url = "http://127.0.0.1:8080";
    private int rows = 20;
    private int warmup = 15;
    private int duration = 15;
    private int repeats = 3;
    private int threads = 4;
    private int connections = 32;
    private String label = "";
    private Path output;
    private List<String> engines = List.of("harmonia", "harmonia-interpreted", "thymeleaf", "jte");
    private boolean memory = true;
    private double memoryInterval = 0.5;

    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(10)).build();
    private Path module;
    private String wrk;

    public static void main(String[] args) throws Exception {
        Benchmark benchmark = new Benchmark();
        benchmark.parse(args);
        benchmark.run();
    }

    private static void fail(String message) {
        System.err.println("benchmark: error: " + message);
        System.exit(2);
    }

    private static int positive(String option, String value) {
        try {
            int number = Integer.parseInt(value);
            if (number >= 1) {
                return number;
            }
        } catch (NumberFormatException ignored) {
            // reported below
        }
        fail(option + " must be a positive integer");
        return 0;
    }

    private void parse(String[] args) {
        boolean memoryExplicit = false;
        for (int i = 0; i < args.length; i++) {
            String option = args[i];
            switch (option) {
                case "-h", "--help" -> {
                    System.out.println("""
                            Options:
                              --url URL              server base URL (default http://127.0.0.1:8080)
                              --rows N               20, 200 or 1000 (default 20)
                              --warmup S             seconds per engine per trial (default 15)
                              --duration S           seconds per measured trial (default 15)
                              --repeats N            trials per engine (default 3)
                              --threads N            wrk threads (default 4)
                              --connections N        wrk connections (default 32)
                              --label TEXT           JDK, JVM flags, hardware, or revision notes
                              --output DIR           result directory (default build/benchmark-results/<UTC>)
                              --engines E [E ...]    harmonia harmonia-interpreted harmonia-writer thymeleaf jte thim (thim needs -PwithThim=true)
                              --memory | --no-memory collect server memory and allocations (default on)
                              --memory-interval S    seconds between memory samples (default 0.5)""");
                    System.exit(0);
                }
                case "--url" -> url = value(args, ++i, option);
                case "--rows" -> {
                    rows = positive(option, value(args, ++i, option));
                    if (rows != 20 && rows != 200 && rows != 1000) {
                        fail("--rows must be one of 20, 200, 1000");
                    }
                }
                case "--warmup" -> warmup = positive(option, value(args, ++i, option));
                case "--duration" -> duration = positive(option, value(args, ++i, option));
                case "--repeats" -> repeats = positive(option, value(args, ++i, option));
                case "--threads" -> threads = positive(option, value(args, ++i, option));
                case "--connections" -> connections = positive(option, value(args, ++i, option));
                case "--label" -> label = value(args, ++i, option);
                case "--output" -> output = Paths.get(value(args, ++i, option));
                case "--memory-interval" -> {
                    try {
                        memoryInterval = Double.parseDouble(value(args, ++i, option));
                    } catch (NumberFormatException e) {
                        memoryInterval = -1;
                    }
                    if (!(memoryInterval > 0 && memoryInterval < Double.POSITIVE_INFINITY)) {
                        fail("--memory-interval must be a finite positive number");
                    }
                }
                case "--memory", "--no-memory" -> {
                    boolean requested = option.equals("--memory");
                    if (memoryExplicit && requested != memory) {
                        fail("--memory and --no-memory are mutually exclusive");
                    }
                    memoryExplicit = true;
                    memory = requested;
                }
                case "--engines" -> {
                    List<String> list = new ArrayList<>();
                    while (i + 1 < args.length && !args[i + 1].startsWith("--")) {
                        list.add(args[++i]);
                    }
                    if (list.isEmpty()) {
                        fail("--engines requires at least one engine");
                    }
                    for (String engine : list) {
                        if (!ALL_ENGINES.contains(engine)) {
                            fail("invalid engine '" + engine + "' (choose from " + ALL_ENGINES + ")");
                        }
                    }
                    if (list.stream().distinct().count() != list.size()) {
                        fail("--engines must not contain duplicates");
                    }
                    engines = list;
                }
                default -> fail("unknown option " + option);
            }
        }
        if (connections < threads) {
            fail("--connections must be at least --threads");
        }
    }

    private static String value(String[] args, int index, String option) {
        if (index >= args.length) {
            fail(option + " requires a value");
        }
        return args[index];
    }

    private static String findOnPath(String program) {
        String path = System.getenv("PATH");
        if (path != null) {
            for (String dir : path.split(java.io.File.pathSeparator)) {
                Path candidate = Paths.get(dir, program);
                if (Files.isRegularFile(candidate) && Files.isExecutable(candidate)) {
                    return candidate.toString();
                }
            }
        }
        return null;
    }

    private String base() {
        return url.replaceAll("/+$", "");
    }

    private record Response(int status, String contentType, String body) {}

    private Response request(String target, String method) throws IOException, InterruptedException {
        HttpRequest.Builder builder = HttpRequest.newBuilder(URI.create(target)).timeout(Duration.ofSeconds(30));
        HttpRequest request = method.equals("POST")
                ? builder.POST(HttpRequest.BodyPublishers.noBody()).build()
                : builder.GET().build();
        HttpResponse<String> response = http.send(request, HttpResponse.BodyHandlers.ofString());
        return new Response(response.statusCode(), response.headers().firstValue("Content-Type").orElse(""),
                response.body());
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> serverMetrics(String action, String engine) throws IOException, InterruptedException {
        String target = base() + "/benchmark/metrics" + action + (engine != null ? "?engine=" + engine : "");
        Response response = request(target, action.isEmpty() ? "GET" : "POST");
        if (response.status() != 200) {
            throw new IOException("HTTP " + response.status() + " from " + target);
        }
        return (Map<String, Object>) Json.parse(response.body());
    }

    private void run() throws Exception {
        wrk = findOnPath("wrk");
        if (wrk == null) {
            fail("Install wrk (https://github.com/wg/wrk) and make it available on PATH");
        }
        module = locateModule();
        String timestamp = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmssSSSSSS'Z'")
                .format(ZonedDateTime.now(ZoneOffset.UTC));
        Path out = output != null ? output : module.resolve("build").resolve("benchmark-results").resolve(timestamp);
        if (Files.exists(out)) {
            fail("output directory already exists: " + out);
        }
        Files.createDirectories(out);

        Map<String, String> urls = new LinkedHashMap<>();
        for (String engine : engines) {
            urls.put(engine, base() + "/benchmark/" + engine + "?rows=" + rows);
        }
        for (Map.Entry<String, String> entry : urls.entrySet()) {
            checkEndpoint(entry.getKey(), entry.getValue());
        }
        if (memory) {
            try {
                serverMetrics("", null);
            } catch (IOException e) {
                fail("Memory metrics are unavailable (" + e.getMessage() + "). Rebuild with "
                        + "./gradlew :benchmarks:spring-boot:installDist and restart the server with "
                        + "--benchmark.memory.enabled=true, or use --no-memory for throughput only.");
            }
        }

        List<Object> trials = new ArrayList<>();
        Map<String, Object> report = new LinkedHashMap<>();
        report.put("timestamp_utc", timestamp);
        report.put("load_generator_platform", System.getProperty("os.name") + "-" + System.getProperty("os.version")
                + "-" + System.getProperty("os.arch"));
        report.put("settings", settings(out));
        report.put("trials", trials);

        for (int repeat = 0; repeat < repeats; repeat++) {
            int shift = repeat % engines.size();
            List<String> order = new ArrayList<>(engines.subList(shift, engines.size()));
            order.addAll(engines.subList(0, shift));
            for (String engine : order) {
                System.out.printf("Trial %d/%d: warming %s%n", repeat + 1, repeats, engine);
                trial(out, urls.get(engine), engine, warmup, (repeat + 1) + "-" + engine + "-warmup.txt", false);
                Map<String, Object> metrics = trial(out, urls.get(engine), engine, duration,
                        (repeat + 1) + "-" + engine + ".txt", memory);
                Map<String, Object> entry = new LinkedHashMap<>();
                entry.put("engine", engine);
                entry.put("trial", repeat + 1);
                entry.putAll(metrics);
                trials.add(entry);
                Files.writeString(out.resolve("results.json"), Json.write(report) + "\n");
                System.out.printf("  %.1f requests/s, p95 %.3f ms%n", num(metrics.get("requests_per_second")),
                        num(metrics.get("p95_ms")));
                if (memory) {
                    printMemory(memoryOf(metrics));
                }
            }
        }
        summary(trials, out);
    }

    private Path locateModule() {
        String property = System.getProperty("benchmark.module");
        if (property != null) {
            return Paths.get(property).toAbsolutePath();
        }
        for (Path candidate : List.of(Paths.get("benchmarks/spring-boot"), Paths.get("."),
                Paths.get("benchmarks/spring-boot/scripts").resolve(".."))) {
            if (Files.isRegularFile(candidate.resolve("scripts/latency.lua"))) {
                return candidate.toAbsolutePath().normalize();
            }
        }
        fail("Cannot locate benchmarks/spring-boot; run from the repository root or pass "
                + "-Dbenchmark.module=<path> (e.g. java -Dbenchmark.module=... Benchmark.java)");
        return null;
    }

    private Map<String, Object> settings(Path out) {
        Map<String, Object> settings = new LinkedHashMap<>();
        settings.put("url", url);
        settings.put("rows", rows);
        settings.put("warmup", warmup);
        settings.put("duration", duration);
        settings.put("repeats", repeats);
        settings.put("threads", threads);
        settings.put("connections", connections);
        settings.put("label", label);
        settings.put("output", out.toString());
        settings.put("engines", new ArrayList<>(engines));
        settings.put("memory", memory);
        settings.put("memory_interval", memoryInterval);
        return settings;
    }

    private void checkEndpoint(String engine, String target) throws Exception {
        Response response;
        try {
            response = request(target, "GET");
        } catch (IOException e) {
            fail("Cannot connect to " + engine + " at " + target + ": " + e.getMessage()
                    + ". Start the benchmark application and check --url.");
            return;
        }
        if (response.status() == 404 && engine.equals("thim")) {
            fail("Thim endpoint is missing at " + target + ". Use JDK 27 and build with -PwithThim=true, "
                    + "then restart the server (or the distribution built with -PwithThim=true).");
        }
        if (response.status() != 200) {
            fail(engine + " endpoint returned HTTP " + response.status() + " at " + target
                    + ". Check --url and restart the correct benchmark application.");
        }
        if (!response.contentType().toLowerCase().startsWith("text/html")) {
            fail("Unexpected response from " + engine + " at " + target + ": Content-Type "
                    + response.contentType());
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> trial(Path out, String target, String engine, int seconds, String filename,
            boolean collectMemory) throws Exception {
        List<String> command = List.of(wrk, "--latency", "-t", String.valueOf(threads), "-c",
                String.valueOf(connections), "-d", seconds + "s", "-s",
                module.resolve("scripts").resolve("latency.lua").toString(), target);
        List<Object> samples = new ArrayList<>();
        long start = System.nanoTime();
        Process process = null;
        boolean started = false;
        String stdout;
        try {
            if (collectMemory) {
                Map<String, Object> baseline = serverMetrics("/start", engine);
                started = true;
                samples.add(sample(0, baseline));
            }
            Path capture = out.resolve(filename);
            process = new ProcessBuilder(command).redirectErrorStream(true)
                    .redirectOutput(capture.toFile()).start();
            while (collectMemory && process.isAlive()) {
                if (!process.waitFor((long) (memoryInterval * 1000), TimeUnit.MILLISECONDS)) {
                    samples.add(sample((System.nanoTime() - start) / 1e9, serverMetrics("", null)));
                }
            }
            int exit = process.waitFor();
            stdout = Files.readString(capture, StandardCharsets.UTF_8);
            if (exit != 0) {
                throw new IOException("wrk exited with " + exit + ":\n" + stdout);
            }
        } finally {
            if (process != null && process.isAlive()) {
                process.destroyForcibly();
            }
            if (started) {
                samples.add(sample((System.nanoTime() - start) / 1e9, serverMetrics("/stop", null)));
            }
        }
        String line = Arrays.stream(stdout.split("\\R")).filter(l -> l.startsWith(MARKER)).findFirst()
                .orElseThrow(() -> new IOException("wrk produced no BENCHMARK_JSON line; see " + out.resolve(filename)));
        Map<String, Object> metrics = (Map<String, Object>) Json.parse(line.substring(MARKER.length()));
        if (num(metrics.get("errors")) != 0 || num(metrics.get("requests")) == 0) {
            throw new IllegalStateException("Invalid trial for " + engine + ": " + metrics + "; see "
                    + out.resolve(filename));
        }
        if (collectMemory) {
            Map<String, Object> summary = summarizeMemory(samples);
            metrics.put("memory", summary);
            if (num(summary.get("completed_requests")) == 0) {
                throw new IllegalStateException(
                        "No server requests were measured; check the benchmark server and URL");
            }
        }
        return metrics;
    }

    private static Map<String, Object> sample(double elapsed, Map<String, Object> snapshot) {
        Map<String, Object> sample = new LinkedHashMap<>();
        sample.put("elapsed_seconds", elapsed);
        sample.put("snapshot", snapshot);
        return sample;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> memoryOf(Map<String, Object> metrics) {
        return (Map<String, Object>) metrics.get("memory");
    }

    private static double num(Object value) {
        return ((Number) value).doubleValue();
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> snapshot(Object sample) {
        return (Map<String, Object>) ((Map<String, Object>) sample).get("snapshot");
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> summarizeMemory(List<Object> samples) {
        Map<String, Object> before = snapshot(samples.get(0));
        Map<String, Object> after = snapshot(samples.get(samples.size() - 1));
        Map<String, Object> session = (Map<String, Object>) after.get("session");
        double allocationRequests = num(session.get("allocationRequests"));
        boolean allocationSupported = Boolean.TRUE.equals(after.get("allocationSupported"));
        double heapPeak = Double.NEGATIVE_INFINITY;
        double committedPeak = Double.NEGATIVE_INFINITY;
        double nonHeapPeak = Double.NEGATIVE_INFINITY;
        Double rssPeak = null;
        for (Object sample : samples) {
            Map<String, Object> snap = snapshot(sample);
            heapPeak = Math.max(heapPeak, num(snap.get("heapUsedBytes")));
            committedPeak = Math.max(committedPeak, num(snap.get("heapCommittedBytes")));
            nonHeapPeak = Math.max(nonHeapPeak, num(snap.get("nonHeapUsedBytes")));
            if (snap.get("residentSetBytes") != null) {
                double rss = num(snap.get("residentSetBytes"));
                rssPeak = rssPeak == null ? rss : Math.max(rssPeak, rss);
            }
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("heap_used_before_bytes", before.get("heapUsedBytes"));
        summary.put("heap_used_after_bytes", after.get("heapUsedBytes"));
        summary.put("sampled_heap_used_peak_bytes", heapPeak);
        summary.put("sampled_heap_committed_peak_bytes", committedPeak);
        summary.put("sampled_non_heap_used_peak_bytes", nonHeapPeak);
        summary.put("sampled_resident_set_peak_bytes", rssPeak);
        summary.put("completed_requests", session.get("completedRequests"));
        summary.put("allocation_requests", session.get("allocationRequests"));
        summary.put("allocated_bytes", allocationSupported ? session.get("allocatedBytes") : null);
        summary.put("allocated_bytes_per_request",
                allocationRequests != 0 ? num(session.get("allocatedBytes")) / allocationRequests : null);
        summary.put("gc_collections", num(after.get("gcCollections")) - num(before.get("gcCollections")));
        summary.put("gc_time_ms", num(after.get("gcTimeMillis")) - num(before.get("gcTimeMillis")));
        summary.put("samples", samples);
        return summary;
    }

    private static void printMemory(Map<String, Object> memory) {
        Object allocation = memory.get("allocated_bytes_per_request");
        String formatted = allocation != null
                ? String.format("%.1f KiB/request", num(allocation) / 1024) : "unavailable";
        Object rss = memory.get("sampled_resident_set_peak_bytes");
        String rssFormatted = rss != null ? String.format(", sampled peak RSS %.1f MiB", num(rss) / 1048576) : "";
        System.out.printf("  Allocations %s, sampled peak heap %.1f MiB%s, GC %d collections / %d ms%n", formatted,
                num(memory.get("sampled_heap_used_peak_bytes")) / 1048576, rssFormatted,
                (long) num(memory.get("gc_collections")), (long) num(memory.get("gc_time_ms")));
    }

    private static double median(List<Double> values) {
        List<Double> sorted = new ArrayList<>(values);
        Collections.sort(sorted);
        int n = sorted.size();
        return n % 2 == 1 ? sorted.get(n / 2) : (sorted.get(n / 2 - 1) + sorted.get(n / 2)) / 2;
    }

    @SuppressWarnings("unchecked")
    private void summary(List<Object> trials, Path out) {
        System.out.println("\nMedian metrics across measured trials:");
        for (String engine : engines) {
            List<Map<String, Object>> own = new ArrayList<>();
            for (Object trial : trials) {
                Map<String, Object> map = (Map<String, Object>) trial;
                if (engine.equals(map.get("engine"))) {
                    own.add(map);
                }
            }
            System.out.printf("  %s: %.1f requests/s%n", engine,
                    median(own.stream().map(t -> num(t.get("requests_per_second"))).toList()));
            List<Map<String, Object>> memories = own.stream().filter(t -> t.containsKey("memory"))
                    .map(Benchmark::memoryOf).toList();
            if (memories.isEmpty()) {
                continue;
            }
            List<Double> allocations = memories.stream().map(m -> m.get("allocated_bytes_per_request"))
                    .filter(v -> v != null).map(Benchmark::num).toList();
            List<Double> resident = memories.stream().map(m -> m.get("sampled_resident_set_peak_bytes"))
                    .filter(v -> v != null).map(Benchmark::num).toList();
            String allocated = allocations.isEmpty() ? "unavailable"
                    : String.format("%.1f KiB/request", median(allocations) / 1024);
            String rss = resident.isEmpty() ? "unavailable" : String.format("%.1f MiB", median(resident) / 1048576);
            double heap = median(memories.stream().map(m -> num(m.get("sampled_heap_used_peak_bytes"))).toList());
            System.out.printf("    Allocations %s, sampled peak heap %.1f MiB, sampled peak RSS %s, "
                            + "GC %s collections / %s ms%n", allocated, heap / 1048576, rss,
                    trim(median(memories.stream().map(m -> num(m.get("gc_collections"))).toList())),
                    trim(median(memories.stream().map(m -> num(m.get("gc_time_ms"))).toList())));
        }
        System.out.println("Raw output and JSON: " + out);
    }

    private static String trim(double value) {
        return value == Math.rint(value) ? String.valueOf((long) value) : String.valueOf(value);
    }

    /** Minimal JSON reader/writer covering what the benchmark server and wrk emit. */
    private static final class Json {
        private final String text;
        private int pos;

        private Json(String text) {
            this.text = text;
        }

        static Object parse(String text) {
            Json json = new Json(text);
            Object value = json.value();
            json.skipWhitespace();
            if (json.pos != text.length()) {
                throw new IllegalArgumentException("Trailing JSON content at " + json.pos);
            }
            return value;
        }

        private void skipWhitespace() {
            while (pos < text.length() && Character.isWhitespace(text.charAt(pos))) {
                pos++;
            }
        }

        private Object value() {
            skipWhitespace();
            char c = text.charAt(pos);
            switch (c) {
                case '{' -> {
                    pos++;
                    Map<String, Object> map = new LinkedHashMap<>();
                    skipWhitespace();
                    if (text.charAt(pos) == '}') {
                        pos++;
                        return map;
                    }
                    while (true) {
                        skipWhitespace();
                        String key = string();
                        skipWhitespace();
                        expect(':');
                        map.put(key, value());
                        skipWhitespace();
                        if (text.charAt(pos) == ',') {
                            pos++;
                        } else {
                            expect('}');
                            return map;
                        }
                    }
                }
                case '[' -> {
                    pos++;
                    List<Object> list = new ArrayList<>();
                    skipWhitespace();
                    if (text.charAt(pos) == ']') {
                        pos++;
                        return list;
                    }
                    while (true) {
                        list.add(value());
                        skipWhitespace();
                        if (text.charAt(pos) == ',') {
                            pos++;
                        } else {
                            expect(']');
                            return list;
                        }
                    }
                }
                case '"' -> {
                    return string();
                }
                default -> {
                    return literal();
                }
            }
        }

        private void expect(char expected) {
            if (text.charAt(pos) != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "' at " + pos);
            }
            pos++;
        }

        private Object literal() {
            int start = pos;
            while (pos < text.length() && ",]} \t\r\n".indexOf(text.charAt(pos)) < 0) {
                pos++;
            }
            String token = text.substring(start, pos);
            switch (token) {
                case "true":
                    return Boolean.TRUE;
                case "false":
                    return Boolean.FALSE;
                case "null":
                    return null;
                default:
                    if (token.matches("-?\\d+")) {
                        return Long.parseLong(token);
                    }
                    return Double.parseDouble(token);
            }
        }

        private String string() {
            expect('"');
            StringBuilder builder = new StringBuilder();
            while (true) {
                char c = text.charAt(pos++);
                if (c == '"') {
                    return builder.toString();
                }
                if (c != '\\') {
                    builder.append(c);
                    continue;
                }
                char escaped = text.charAt(pos++);
                switch (escaped) {
                    case 'n' -> builder.append('\n');
                    case 't' -> builder.append('\t');
                    case 'r' -> builder.append('\r');
                    case 'b' -> builder.append('\b');
                    case 'f' -> builder.append('\f');
                    case 'u' -> {
                        builder.append((char) Integer.parseInt(text.substring(pos, pos + 4), 16));
                        pos += 4;
                    }
                    default -> builder.append(escaped);
                }
            }
        }

        static String write(Object value) {
            StringBuilder builder = new StringBuilder();
            write(value, builder, 0);
            return builder.toString();
        }

        private static void indent(StringBuilder builder, int level) {
            builder.append("  ".repeat(level));
        }

        @SuppressWarnings("unchecked")
        private static void write(Object value, StringBuilder builder, int level) {
            if (value == null) {
                builder.append("null");
            } else if (value instanceof Map<?, ?> map) {
                if (map.isEmpty()) {
                    builder.append("{}");
                    return;
                }
                builder.append("{\n");
                int index = 0;
                for (Map.Entry<String, Object> entry : ((Map<String, Object>) map).entrySet()) {
                    indent(builder, level + 1);
                    quote(entry.getKey(), builder);
                    builder.append(": ");
                    write(entry.getValue(), builder, level + 1);
                    builder.append(++index < map.size() ? ",\n" : "\n");
                }
                indent(builder, level);
                builder.append('}');
            } else if (value instanceof List<?> list) {
                if (list.isEmpty()) {
                    builder.append("[]");
                    return;
                }
                builder.append("[\n");
                for (int i = 0; i < list.size(); i++) {
                    indent(builder, level + 1);
                    write(list.get(i), builder, level + 1);
                    builder.append(i + 1 < list.size() ? ",\n" : "\n");
                }
                indent(builder, level);
                builder.append(']');
            } else if (value instanceof String string) {
                quote(string, builder);
            } else if (value instanceof Double number) {
                builder.append(number == Math.rint(number) && Math.abs(number) < 1e15
                        ? String.valueOf(number.longValue()) + ".0" : number.toString());
            } else {
                builder.append(value);
            }
        }

        private static void quote(String string, StringBuilder builder) {
            builder.append('"');
            for (char c : string.toCharArray()) {
                switch (c) {
                    case '"' -> builder.append("\\\"");
                    case '\\' -> builder.append("\\\\");
                    case '\n' -> builder.append("\\n");
                    case '\r' -> builder.append("\\r");
                    case '\t' -> builder.append("\\t");
                    default -> {
                        if (c < 0x20) {
                            builder.append(String.format("\\u%04x", (int) c));
                        } else {
                            builder.append(c);
                        }
                    }
                }
            }
            builder.append('"');
        }
    }
}
