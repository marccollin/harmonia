package example;

public record Product(String name) {
    @dev.harmonia.api.TemplateCallable
    public String label(String prefix) {
        return prefix + name;
    }
}
