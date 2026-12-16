# Spring Boot template comparison

This module compares Harmonia, Thymeleaf and jte through real Spring MVC HTTP
requests. All three engines run in one Spring Boot application with the same
Tomcat configuration. Each endpoint returns a rendered HTML string through the
same Spring response handling path.

The workload renders an order table with a loop, property access, conditional
status markup, dynamic attributes, and escaped text. Immutable fixtures with
20, 200, or 1000 orders are created at startup; each request creates its render
context and output. HTML output is never cached.

* Harmonia validates the template and generates typed model accessors and its
  registry during the build. Its singleton Spring bean compiles render programs
  at startup and reuses them. Development reload is disabled.
* Thymeleaf uses the Spring Boot starter and its default Spring template engine,
  with template caching enabled. Warmup loads the template into its cache.
* jte 3.2.1 generates Java from the template during the build; javac compiles that
  source. A singleton Spring bean uses `createPrecompiled`, with no runtime
  template compilation. Spring MVC calls this bean directly, as it does for the
  other engines; the jte Spring view resolver is not used.

Spring Boot is pinned by the repository's version catalog (currently 3.5.5).
Its BOM selects the Thymeleaf version. `gradle.lockfile` records resolved engine
versions. The application compiles for Java 17, matching the other modules.

## Optional Thim comparison

Thim 0.13.0 can join the same application and HTTP comparison. It requires
**JDK 27** for both the build and the benchmark server. Set `JAVA_HOME` to a
JDK 27 installation before running:

```bash
./gradlew -PwithThim=true :benchmarks:spring-boot:test :benchmarks:spring-boot:installDist
JAVA_OPTS='-Xms1g -Xmx1g' benchmarks/spring-boot/build/install/spring-boot/bin/spring-boot
```

Then run the four-engine comparison:

```bash
java benchmarks/spring-boot/scripts/Benchmark.java \
  --engines harmonia thymeleaf jte thim --rows 20 --label 'JDK 27, -Xms1g -Xmx1g'
```

The additional endpoint is `/benchmark/thim`, with the same supported row counts.
Output-equivalence, invalid-workload, and allocation tests include Thim when
`-PwithThim=true` is set. Without that flag, the original three-engine build
and runner defaults remain unchanged. Rebuild the distribution when changing modes.

### Running from IntelliJ

The Thim controller and dependency are included only when the **Gradle project
is imported with `withThim=true`**. Selecting JDK 27 in an application run
configuration alone does not enable Thim.

Set the Gradle JVM to JDK 27 and add
`-Dorg.gradle.project.withThim=true` to the Gradle JVM options used for project
import. Reload all Gradle projects so IntelliJ includes `src/thim/java` and the
Thim dependency, then run `BenchmarkApplication` using JDK 27 and the
`benchmarks:spring-boot` main module classpath. Build through Gradle to generate
the renderers before running. Stop and restart any existing benchmark process
after the reload.

Alternatively, set `withThim=true` in your local Gradle user properties
(`~/.gradle/gradle.properties`) before reloading; this affects other builds using
the same property, so remove it when no longer needed. Do not set the property
only as a program argument or application JVM option: that is too late to change
Gradle's source sets or dependencies.

Check `http://localhost:8080/benchmark/thim?rows=20` before starting the runner.
A 404 with the other three endpoints working means the running application was
built/imported without Thim, or uses an outdated classpath.

The isolated `benchmarks/thim` build uses Thim's published KSP compiler to
generate real renderers and static HTML resources at build time. The compiler
runs in a separate Java process: the published Thim Gradle plugin could not be
loaded by this wrapper's instrumentation because its classes target JDK 27.
Thim's Spring adapter is not used, avoiding its Spring 7/Boot 4 requirement;
the dependency-free runtime is called directly inside the existing Boot 3 MVC
application, just like jte.

Thim uses a separate typed page model populated from the same startup fixtures.
Its strict-template compilation remains enabled, while strict model checking is
disabled to allow the benchmark's read-only Java `List` fixtures. Each request
creates Thim's context and byte output buffer, renders and flushes, then converts
UTF-8 output to a string so all four endpoints use the same Spring response path.
That conversion and buffering are included in timing and allocations; this is
not a comparison of Thim's direct servlet streaming adapter.

The Thim-enabled application's dependency versions are recorded separately in
`gradle-thim.lockfile`; the compiler build has its own `gradle.lockfile`.
All engines run on the same JDK 27 JVM in this mode. Do not compare those numbers
directly with earlier runs made on a different JDK. Whole-process memory and GC
metrics include all four engines in this mode.

## Build and check equivalent output

From the repository root:

```bash
./gradlew :benchmarks:spring-boot:test :benchmarks:spring-boot:installDist
```

The tests make HTTP requests to every engine for each workload, compare parsed
HTML, and check row count, escaping, attributes, and conditional markup. Invalid
workload sizes return HTTP 400.

## Start the server

Run the installed distribution, keeping Gradle out of the measurement:

```bash
JAVA_OPTS='-Xms1g -Xmx1g' benchmarks/spring-boot/build/install/spring-boot/bin/spring-boot
```

`/benchmark/harmonia-interpreted` renders the same template with the runtime interpreter, to compare against the
compiled renderer served by `/benchmark/harmonia`.

The endpoints are `/benchmark/harmonia`, `/benchmark/thymeleaf`, and
`/benchmark/jte`. All accept `?rows=20`, `?rows=200`, or `?rows=1000` (default 20).
`/benchmark/harmonia-writer` renders the same template straight into the servlet writer, the way
the Spring view resolver does, so it measures the real response path; select it with
`--engines harmonia-writer`.
Compression and access logging are disabled. HTML escaping remains enabled.

## Run the comparison

Install [wrk](https://github.com/wg/wrk) and a JDK 17 or newer (the runner is a single-file Java program), then run in
another terminal:

```bash
java benchmarks/spring-boot/scripts/Benchmark.java --rows 20 --label 'JDK 21, -Xms1g -Xmx1g'
```

By default, the runner warms each engine for 15 seconds before each 15-second
measurement, with four load-generator threads, 32 connections, and three trials.
It runs engines sequentially and rotates their order. Results include requests
per second, p50/p95/p99 latency, transferred bytes, error count, and memory
measurements. The final summary includes median throughput, allocations per
request, sampled peak heap/RSS, and GC metrics for each engine. Trials with
HTTP or socket errors fail. Raw wrk reports, settings, and trial metrics are
saved under `build/benchmark-results/<UTC timestamp>/`.

```bash
java benchmarks/spring-boot/scripts/Benchmark.java --rows 1000 --warmup 30 --duration 30 --repeats 5
```

## Memory and allocations

Memory collection is enabled by default in both the benchmark server and runner.
Rebuild and restart the distribution after updating the code:

```bash
./gradlew :benchmarks:spring-boot:test :benchmarks:spring-boot:installDist
JAVA_OPTS='-Xms1g -Xmx1g' benchmarks/spring-boot/build/install/spring-boot/bin/spring-boot
```

The benchmark script only sends requests; it does not rebuild or restart the
server. Stop any already-running benchmark JVM before launching the rebuilt
distribution, or the measurements may still be from the previous code.

In another terminal:

```bash
java benchmarks/spring-boot/scripts/Benchmark.java --rows 20
```

The existing `--memory` option remains supported. If the server's metrics endpoint
is unavailable, the runner reports how to rebuild/restart rather than silently
omitting memory measurements.

For each measured trial, the runner displays and saves:

* Allocated bytes per completed request, measured using the JVM's per-thread
  allocation counter around the Spring servlet filter chain. This includes
  rendering, model/context creation, Spring MVC, and response writing inside
  that chain. It excludes allocations on other threads and work outside the
  filter; it is not the number of bytes retained after a request.
* Heap used before/after the trial and its sampled peak; committed heap and
  non-heap sampled peaks are also saved in JSON.
* Sampled peak resident memory (RSS) of the server process on Linux. RSS includes
  heap and resident native/shared pages. It is unavailable on other platforms.
* GC collection count and cumulative collection time during the trial.

Memory is sampled every 0.5 seconds using the server's `/benchmark/metrics`
endpoint. Change the interval with `--memory-interval 1`. Raw samples are included
in `results.json`. Peaks are sampled, so short spikes can be missed. A JVM without
per-thread allocation support reports allocations as unavailable.

The runner enables allocation counting only for the selected engine's measured
requests, after warmup, and resets counters between trials. The denominator is
the number of server requests with valid allocation measurements, which can
differ slightly from wrk's response count near trial boundaries. GC and memory
samples describe the whole server JVM, including all three engines, their caches,
and monitoring requests; they cannot identify an individual engine's retained
memory. Heap usage changes with GC timing, so heap growth alone does not measure
total allocations or a leak. Allocation per request is the more useful comparison
for temporary object creation.

Instrumentation and monitoring add overhead. For a throughput-only run, use
`--no-memory`. To also remove the allocation filter and metrics endpoints, start
the server with `--benchmark.memory.enabled=false`:

```bash
JAVA_OPTS='-Xms1g -Xmx1g' benchmarks/spring-boot/build/install/spring-boot/bin/spring-boot --benchmark.memory.enabled=false
java benchmarks/spring-boot/scripts/Benchmark.java --rows 20 --no-memory
```

Keep throughput-only runs separate from memory runs and use the same settings
for all engines. No forced GC is performed. Memory instrumentation is scoped to
this benchmark module.

Use the same JDK, JVM flags, hardware, connection count, and workload for a
comparison. Run without a debugger or development reload, and record the
revision and hardware in `--label`. A separate load-generator machine can use
`--url http://server:8080` to reduce competition for CPU. Check both throughput
and tail latency, and repeat at several connection counts to identify saturation.

These results measure warm HTTP request performance, including Spring MVC,
Tomcat, networking, context creation, rendering, and output allocation. They do
not isolate engine execution time or measure startup/build cost. The engines
share a JVM, so GC and JIT history can affect later trials; repeated process runs
help assess that variation. wrk uses a closed-loop workload, so its latency
percentiles describe this load pattern rather than a fixed arrival-rate service
level. No comparative performance claim is made until measurements are run.

## Result on a i3-10100

Median metrics across measured trials:
harmonia: 46185.4 requests/s
    Allocations 30.6 KiB/request, sampled peak heap 623.1 MiB, sampled peak RSS 903.8 MiB, GC 36 collections / 39 ms
  thymeleaf: 13267.0 requests/s
    Allocations 255.7 KiB/request, sampled peak heap 626.0 MiB, sampled peak RSS 903.1 MiB, GC 83 collections / 98 ms
  jte: 75325.8 requests/s
    Allocations 25.0 KiB/request, sampled peak heap 573.8 MiB, sampled peak RSS 903.5 MiB, GC 49 collections / 43 ms
  thim: 71369.2 requests/s
    Allocations 36.1 KiB/request, sampled peak heap 623.3 MiB, sampled peak RSS 904.2 MiB, GC 66 collections / 63 ms