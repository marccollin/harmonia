package dev.harmonia.api.access;

import java.util.List;

/** Provides template-safe access to one model type without reflective member lookup. */
public interface ModelAccessor {
    /** The exact model type handled by this accessor. */
    Class<?> modelType();

    /** Members available to template expressions. */
    List<AccessMember> members();

    /** Reads the member identified by its generated id. */
    AccessResult read(Object target, int memberId);

    /** Invokes the member identified by its generated id. */
    AccessResult invoke(Object target, int memberId, Object[] arguments);

    /** Reads an indexed value from the target. */
    AccessResult index(Object target, Object index);
}
