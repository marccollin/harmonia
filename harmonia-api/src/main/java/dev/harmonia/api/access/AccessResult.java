package dev.harmonia.api.access;

import java.util.Objects;

/** Result of reading a model value through a generated accessor. */
public record AccessResult(Status status, Object value) {
    /** Distinguishes a missing member from a member whose value is {@code null}. */
    public enum Status {
        /** A non-null value was returned. */
        RESOLVED,
        /** The member exists and its value is null. */
        NULL,
        /** The member or index could not be resolved. */
        UNRESOLVED
    }

    public AccessResult {
        Objects.requireNonNull(status, "status");
        if (status != Status.RESOLVED && value != null) {
            throw new IllegalArgumentException("Only resolved results may contain a value");
        }
    }

    /** Creates a result for a value that may be null. */
    public static AccessResult resolved(Object value) {
        return value == null ? nullValue() : new AccessResult(Status.RESOLVED, value);
    }

    /** Creates a result for an existing member with a null value. */
    public static AccessResult nullValue() {
        return new AccessResult(Status.NULL, null);
    }

    /** Creates a result for a member that cannot be resolved. */
    public static AccessResult unresolved() {
        return new AccessResult(Status.UNRESOLVED, null);
    }
}
