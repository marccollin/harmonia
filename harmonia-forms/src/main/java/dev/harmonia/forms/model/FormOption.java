package dev.harmonia.forms.model;

import java.util.Objects;

/** An ordered, framework-neutral select option. */
public record FormOption(String value, String label) {
    public FormOption {
        value = Objects.requireNonNull(value, "value");
        label = Objects.requireNonNull(label, "label");
    }
}
