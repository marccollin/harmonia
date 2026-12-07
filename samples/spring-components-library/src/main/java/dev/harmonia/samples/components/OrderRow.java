package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;
import java.util.Map;

@Component(name = "order-row", template = "components/order-row.html")
public record OrderRow(@Parameter Map<String, Object> order) {
}
