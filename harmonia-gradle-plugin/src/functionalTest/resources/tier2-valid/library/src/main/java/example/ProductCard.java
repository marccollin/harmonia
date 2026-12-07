package example;

@dev.harmonia.api.Component(name = "product-card", template = "components/product-card.html")
public record ProductCard(@dev.harmonia.api.Parameter Product product) {
}
