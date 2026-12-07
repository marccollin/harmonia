package dev.harmonia.core.source;

/** Identifies the source from which a template resource was loaded. */
public enum ResourceOrigin {
    /** Supplied by the current application. */
    APPLICATION,
    /** Supplied by a dependency. */
    DEPENDENCY,
    /** Created or bundled by code generation. */
    GENERATED
}
