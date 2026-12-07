package dev.harmonia.processor.model;

/** Describes a root value supplied to a template entry point. */
public record RootVariableDeclaration(String name, String type, boolean required) {
}
