package dev.harmonia.api.registry;

/** Supplies a generated registry to a framework integration or application. */
@FunctionalInterface
public interface ComponentRegistryProvider {
    /** Returns the registry produced for this application module. */
    ComponentRegistry registry();
}
