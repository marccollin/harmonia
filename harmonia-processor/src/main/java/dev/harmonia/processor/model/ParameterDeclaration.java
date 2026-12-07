package dev.harmonia.processor.model;

/** Describes a component parameter and its required or default-value behavior. */
public record ParameterDeclaration(String name, String type, boolean required, boolean hasDefault, String defaultValue) {
}
