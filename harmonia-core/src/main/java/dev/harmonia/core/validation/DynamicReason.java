package dev.harmonia.core.validation;

/** Explains why static validation cannot determine an expression's type precisely. */
public enum DynamicReason {
    OBJECT_TYPE,
    RAW_COLLECTION,
    RAW_MAP,
    UNBOUNDED_WILDCARD,
    TYPE_VARIABLE,
    MISSING_STATIC_TYPE,
    INCOMPLETE_SCOPE,
    DYNAMIC_MAP_VALUE,
    INCOMPATIBLE_BRANCHES,
    DYNAMIC_INPUT
}
