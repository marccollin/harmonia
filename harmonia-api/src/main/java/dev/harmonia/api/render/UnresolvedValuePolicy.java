package dev.harmonia.api.render;

/** Controls what rendering does when a template expression cannot be resolved. */
public enum UnresolvedValuePolicy {
    /** Stops rendering with an exception. */
    THROW,
    /** Replaces the unresolved expression with an empty string. */
    EMPTY,
    /** Reports the unresolved expression to the diagnostic sink and emits an empty string. */
    LOG,
    /** Emits the original expression text. */
    ORIGINAL
}
