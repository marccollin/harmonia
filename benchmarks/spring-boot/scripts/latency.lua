-- wrk reports latency values in microseconds and duration in microseconds.
done = function(summary, latency, requests)
    local errors = summary.errors
    io.write(string.format(
        '\nBENCHMARK_JSON {"requests":%d,"requests_per_second":%.3f,"bytes":%d,"p50_ms":%.3f,"p95_ms":%.3f,"p99_ms":%.3f,"errors":%d}\n',
        summary.requests, summary.requests / (summary.duration / 1000000), summary.bytes,
        latency:percentile(50) / 1000, latency:percentile(95) / 1000,
        latency:percentile(99) / 1000,
        errors.connect + errors.read + errors.write + errors.status + errors.timeout))
end
