package dev.harmonia.samples.components;

import dev.harmonia.api.TemplateCallable;

public record SyntaxShowcase(String label) {

    public String getUpperLabel() {
        return label.toUpperCase(java.util.Locale.ROOT);
    }

    @TemplateCallable
    public String decorate(String value) {
        return "« " + value + " »";
    }
}
