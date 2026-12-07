package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import java.util.Map;

@Component(name = "app-shell", template = "components/app-shell.html")
public record AppShell(@Parameter Map<String, Object> user) {
}
