package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "alert-banner", template = "components/alert-banner.html")
public record AlertBanner(
        @Parameter(required = false, hasDefault = true, defaultValue = "Information") String title,
        @Parameter String message,
        @Parameter(required = false, hasDefault = true, defaultValue = "info") String tone,
        @Parameter(required = false, hasDefault = true, defaultValue = "false") boolean dismissible) {
}
