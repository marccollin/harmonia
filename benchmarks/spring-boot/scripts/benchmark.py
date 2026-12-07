#!/usr/bin/env python3
"""Run sequential, warmed HTTP trials against the Spring Boot benchmark app."""
import argparse
import datetime
import json
import pathlib
import platform
import shutil
import statistics
import subprocess
import time
import urllib.error
import urllib.request


def positive(value):
    number = int(value)
    if number < 1:
        raise argparse.ArgumentTypeError("must be positive")
    return number


def positive_seconds(value):
    number = float(value)
    if not 0 < number < float("inf"):
        raise argparse.ArgumentTypeError("must be a finite positive number")
    return number


def summarize_memory(samples):
    before = samples[0]["snapshot"]
    after = samples[-1]["snapshot"]
    session = after["session"]
    allocation_requests = session["allocationRequests"]
    rss = [sample["snapshot"]["residentSetBytes"] for sample in samples
           if sample["snapshot"]["residentSetBytes"] is not None]
    return {
        "heap_used_before_bytes": before["heapUsedBytes"],
        "heap_used_after_bytes": after["heapUsedBytes"],
        "sampled_heap_used_peak_bytes": max(sample["snapshot"]["heapUsedBytes"] for sample in samples),
        "sampled_heap_committed_peak_bytes": max(sample["snapshot"]["heapCommittedBytes"] for sample in samples),
        "sampled_non_heap_used_peak_bytes": max(sample["snapshot"]["nonHeapUsedBytes"] for sample in samples),
        "sampled_resident_set_peak_bytes": max(rss) if rss else None,
        "completed_requests": session["completedRequests"],
        "allocation_requests": allocation_requests,
        "allocated_bytes": session["allocatedBytes"] if after["allocationSupported"] else None,
        "allocated_bytes_per_request": session["allocatedBytes"] / allocation_requests
        if allocation_requests else None,
        "gc_collections": after["gcCollections"] - before["gcCollections"],
        "gc_time_ms": after["gcTimeMillis"] - before["gcTimeMillis"],
        "samples": samples,
    }


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--url", default="http://127.0.0.1:8080")
    parser.add_argument("--rows", type=int, choices=(20, 200, 1000), default=20)
    parser.add_argument("--warmup", type=positive, default=15, help="seconds per engine per trial")
    parser.add_argument("--duration", type=positive, default=15, help="seconds per measured trial")
    parser.add_argument("--repeats", type=positive, default=3)
    parser.add_argument("--threads", type=positive, default=4)
    parser.add_argument("--connections", type=positive, default=32)
    parser.add_argument("--label", default="", help="JDK, JVM flags, hardware, or revision notes")
    parser.add_argument("--output", type=pathlib.Path)
    parser.add_argument("--engines", nargs="+", choices=("harmonia", "thymeleaf", "jte", "thim"),
                        default=["harmonia", "thymeleaf", "jte"],
                        help="engines to compare; thim requires a -PwithThim=true build")
    memory_options = parser.add_mutually_exclusive_group()
    memory_options.add_argument("--memory", action="store_true", dest="memory",
                                help="collect server memory and request allocations (enabled by default)")
    memory_options.add_argument("--no-memory", action="store_false", dest="memory",
                                help="measure throughput and latency without memory collection")
    parser.set_defaults(memory=True)
    parser.add_argument("--memory-interval", type=positive_seconds, default=0.5,
                        help="seconds between server memory samples (default 0.5)")
    args = parser.parse_args()
    if args.connections < args.threads:
        parser.error("--connections must be at least --threads")
    if len(set(args.engines)) != len(args.engines):
        parser.error("--engines must not contain duplicates")
    wrk = shutil.which("wrk")
    if wrk is None:
        parser.error("Install wrk (https://github.com/wg/wrk) and make it available on PATH")

    module = pathlib.Path(__file__).resolve().parents[1]
    timestamp = datetime.datetime.now(datetime.timezone.utc).strftime("%Y%m%dT%H%M%S%fZ")
    output = args.output or module / "build" / "benchmark-results" / timestamp
    output.mkdir(parents=True, exist_ok=False)
    engines = args.engines
    urls = {engine: f"{args.url.rstrip('/')}/benchmark/{engine}?rows={args.rows}" for engine in engines}
    for engine, url in urls.items():
        try:
            with urllib.request.urlopen(url, timeout=30) as response:
                if response.status != 200 or response.headers.get_content_type() != "text/html":
                    parser.error(f"Unexpected response from {engine} at {url}: "
                                 f"HTTP {response.status}, Content-Type {response.headers.get('Content-Type')}")
                response.read()
        except urllib.error.HTTPError as error:
            if engine == "thim" and error.code == 404:
                parser.error(f"Thim endpoint is missing at {url}. Use JDK 27 and enable "
                             "-PwithThim=true when building. In IntelliJ, set Gradle JVM and "
                             "the application JRE to JDK 27, set the Gradle JVM option "
                             "-Dorg.gradle.project.withThim=true, reload the Gradle project, "
                             "and restart BenchmarkApplication. Alternatively, run the "
                             "distribution built with -PwithThim=true.")
            parser.error(f"{engine} endpoint returned HTTP {error.code} at {url}. "
                         "Check --url and restart the correct benchmark application.")
        except urllib.error.URLError as error:
            parser.error(f"Cannot connect to {engine} at {url}: {error.reason}. "
                         "Start the benchmark application and check --url.")

    def server_metrics(action="", engine=None):
        url = args.url.rstrip("/") + "/benchmark/metrics" + action
        if engine is not None:
            url += "?engine=" + engine
        request = urllib.request.Request(url, method="POST" if action else "GET")
        with urllib.request.urlopen(request, timeout=10) as response:
            return json.load(response)

    if args.memory:
        try:
            server_metrics()
        except urllib.error.HTTPError as error:
            if error.code == 404:
                parser.error("Memory metrics are unavailable. Rebuild with "
                             "./gradlew :benchmarks:spring-boot:installDist and restart the server with "
                             "--benchmark.memory.enabled=true, or use --no-memory for throughput only.")
            raise

    report = {
        "timestamp_utc": timestamp,
        "load_generator_platform": platform.platform(),
        "settings": {key: str(value) if isinstance(value, pathlib.Path) else value
                     for key, value in vars(args).items()},
        "trials": [],
    }

    def run(engine, seconds, filename, collect_memory=False):
        command = [wrk, "--latency", "-t", str(args.threads), "-c", str(args.connections),
                   "-d", f"{seconds}s", "-s", str(module / "scripts" / "latency.lua"), urls[engine]]
        samples = []
        start_time = time.monotonic()
        process = None
        started = False
        try:
            if collect_memory:
                baseline = server_metrics("/start", engine)
                started = True
                samples.append({"elapsed_seconds": 0, "snapshot": baseline})
            process = subprocess.Popen(command, text=True, stdout=subprocess.PIPE, stderr=subprocess.STDOUT)
            while collect_memory and process.poll() is None:
                try:
                    process.wait(timeout=args.memory_interval)
                except subprocess.TimeoutExpired:
                    snapshot = server_metrics()
                    samples.append({"elapsed_seconds": time.monotonic() - start_time, "snapshot": snapshot})
            stdout, _ = process.communicate()
            (output / filename).write_text(stdout, encoding="utf-8")
            if process.returncode:
                raise subprocess.CalledProcessError(process.returncode, command, stdout)
        finally:
            if process is not None and process.poll() is None:
                process.kill()
                process.communicate()
            if started:
                stopped = server_metrics("/stop")
                samples.append({"elapsed_seconds": time.monotonic() - start_time, "snapshot": stopped})
        marker = next(line.removeprefix("BENCHMARK_JSON ") for line in stdout.splitlines()
                      if line.startswith("BENCHMARK_JSON "))
        metrics = json.loads(marker)
        if metrics["errors"] or not metrics["requests"]:
            raise RuntimeError(f"Invalid trial for {engine}: {metrics}; see {output / filename}")
        if collect_memory:
            metrics["memory"] = summarize_memory(samples)
            if not metrics["memory"]["completed_requests"]:
                raise RuntimeError("No server requests were measured; check the benchmark server and URL")
        return metrics

    for repeat in range(args.repeats):
        # Rotate first position to reduce consistent order bias.
        order = engines[repeat % len(engines):] + engines[:repeat % len(engines)]
        for engine in order:
            print(f"Trial {repeat + 1}/{args.repeats}: warming {engine}", flush=True)
            run(engine, args.warmup, f"{repeat + 1}-{engine}-warmup.txt")
            metrics = run(engine, args.duration, f"{repeat + 1}-{engine}.txt", collect_memory=args.memory)
            report["trials"].append({"engine": engine, "trial": repeat + 1, **metrics})
            (output / "results.json").write_text(json.dumps(report, indent=2) + "\n", encoding="utf-8")
            print(f"  {metrics['requests_per_second']:.1f} requests/s, "
                  f"p95 {metrics['p95_ms']:.3f} ms", flush=True)
            if args.memory:
                memory = metrics["memory"]
                allocation = memory["allocated_bytes_per_request"]
                formatted = f"{allocation / 1024:.1f} KiB/request" if allocation is not None else "unavailable"
                rss = memory["sampled_resident_set_peak_bytes"]
                rss_formatted = f", sampled peak RSS {rss / 1048576:.1f} MiB" if rss is not None else ""
                print(f"  Allocations {formatted}, sampled peak heap "
                      f"{memory['sampled_heap_used_peak_bytes'] / 1048576:.1f} MiB{rss_formatted}, "
                      f"GC {memory['gc_collections']} collections / {memory['gc_time_ms']} ms", flush=True)

    print("\nMedian metrics across measured trials:")
    for engine in engines:
        scores = [trial["requests_per_second"] for trial in report["trials"] if trial["engine"] == engine]
        print(f"  {engine}: {statistics.median(scores):.1f} requests/s")
        memories = [trial["memory"] for trial in report["trials"]
                    if trial["engine"] == engine and "memory" in trial]
        if memories:
            allocations = [memory["allocated_bytes_per_request"] for memory in memories
                           if memory["allocated_bytes_per_request"] is not None]
            allocated = f"{statistics.median(allocations) / 1024:.1f} KiB/request" if allocations else "unavailable"
            heap_peak = statistics.median(memory["sampled_heap_used_peak_bytes"] for memory in memories)
            resident = [memory["sampled_resident_set_peak_bytes"] for memory in memories
                        if memory["sampled_resident_set_peak_bytes"] is not None]
            rss = f"{statistics.median(resident) / 1048576:.1f} MiB" if resident else "unavailable"
            gc_count = statistics.median(memory["gc_collections"] for memory in memories)
            gc_time = statistics.median(memory["gc_time_ms"] for memory in memories)
            print(f"    Allocations {allocated}, sampled peak heap {heap_peak / 1048576:.1f} MiB, "
                  f"sampled peak RSS {rss}, GC {gc_count:g} collections / {gc_time:g} ms")
    print(f"Raw output and JSON: {output}")


if __name__ == "__main__":
    main()
