package dev.harmonia.forms;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import dev.harmonia.forms.model.FormAttributes;
import dev.harmonia.forms.model.FormOption;
import java.util.List;

@Component(name = "form-select", template = "META-INF/harmonia/templates/forms/select.html")
public record Select(
        @Parameter String id,
        @Parameter String name,
        @Parameter String selectedValue,
        @Parameter List<FormOption> options,
        @Parameter FormAttributes attributes) {
}
