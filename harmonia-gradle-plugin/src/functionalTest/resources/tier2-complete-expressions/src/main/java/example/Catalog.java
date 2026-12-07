package example;

@dev.harmonia.api.Component(name = "catalog", template = "components/catalog.html")
public record Catalog(@dev.harmonia.api.Parameter java.util.List<Product> products) {
}
