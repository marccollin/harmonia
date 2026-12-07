package example;

@dev.harmonia.api.Component(name = "card", template = "components/card.html")
public record Card(@dev.harmonia.api.Parameter(name = "title") String title) {
}
