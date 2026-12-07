package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.FormAttributes;

@Component(name = "form-textarea", template = "META-INF/harmonia/templates/forms/textarea.html")
public record Textarea(
        @Parameter String id,
        @Parameter String name,
        @Parameter String value,
        @Parameter FormAttributes attributes) {
}
