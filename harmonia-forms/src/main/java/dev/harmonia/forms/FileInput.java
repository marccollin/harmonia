package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.FormAttributes;

@Component(name = "form-file-input", template = "META-INF/harmonia/templates/forms/file-input.html")
public record FileInput(
        @Parameter String id,
        @Parameter String name,
        @Parameter FormAttributes attributes) {
}
