package dev.harmonia.benchmarks.spring.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "line-item", template = "components/line-item.html")
public record LineItem(@Parameter String sku, @Parameter boolean gift, @Parameter String state) {
}
