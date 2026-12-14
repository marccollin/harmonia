package example;

@dev.harmonia.api.Component(name = "dyn-card", template = "components/dyn-card.html")
public record Card(@dev.harmonia.api.Parameter Object value) {
}
