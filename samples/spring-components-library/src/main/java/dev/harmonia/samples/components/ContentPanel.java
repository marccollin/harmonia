package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "content-panel", template = "components/content-panel.html")
public record ContentPanel(
        @Parameter String title,
        @Parameter(required = false, hasDefault = true, defaultValue = "") String eyebrow) {
}
