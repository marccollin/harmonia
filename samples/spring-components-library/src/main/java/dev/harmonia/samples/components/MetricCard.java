package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "metric-card", template = "components/metric-card.html")
public record MetricCard(
        @Parameter String label,
        @Parameter Object value,
        @Parameter String tone) {
}
