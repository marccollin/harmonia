package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.FormAttributes;

@Component(name = "form-checkbox", template = "META-INF/harmonia/templates/forms/checkbox.html")
public record Checkbox(
        @Parameter String id,
        @Parameter String name,
        @Parameter String value,
        @Parameter boolean checked,
        @Parameter FormAttributes attributes) {
}
