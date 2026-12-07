package dev.harmonia.samples.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "product-card", template = "components/product-card.html")
public record ProductCard(@Parameter Product product) {
}
