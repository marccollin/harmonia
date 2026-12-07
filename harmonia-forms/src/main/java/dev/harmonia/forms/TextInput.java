package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.FormAttributes;

@Component(name = "form-text-input", template = "META-INF/harmonia/templates/forms/text-input.html")
public record TextInput(
        @Parameter String id,
        @Parameter String name,
        @Parameter String value,
        @Parameter FormAttributes attributes) {
}
