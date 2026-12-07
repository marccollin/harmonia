package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "status-badge", template = "components/status-badge.html")
public record StatusBadge(
        @Parameter String label,
        @Parameter String tone) {
}
