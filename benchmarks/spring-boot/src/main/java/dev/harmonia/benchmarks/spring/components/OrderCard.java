package dev.harmonia.benchmarks.spring.components;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "order-card", template = "components/order-card.html")
public record OrderCard(@Parameter String number, @Parameter boolean delayed) {
}
