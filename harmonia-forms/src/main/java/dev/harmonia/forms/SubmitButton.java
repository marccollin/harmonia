package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.FormAttributes;

@Component(name = "form-submit-button", template = "META-INF/harmonia/templates/forms/submit-button.html")
public record SubmitButton(@Parameter String label, @Parameter FormAttributes attributes) {
}
