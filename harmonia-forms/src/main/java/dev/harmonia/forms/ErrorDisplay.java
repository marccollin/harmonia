package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.ValidationMessage;
import java.util.List;

@Component(name = "form-error", template = "META-INF/harmonia/templates/forms/error-display.html")
public record ErrorDisplay(@Parameter String id, @Parameter List<ValidationMessage> messages) {
}
