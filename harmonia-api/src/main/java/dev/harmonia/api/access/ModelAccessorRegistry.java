package dev.harmonia.api.access;

import java.util.Optional;

/** Finds generated accessors for model types used during rendering. */
public interface ModelAccessorRegistry {
    /** Returns the accessor registered for {@code modelType}, if one is available. */
    Optional<ModelAccessor> find(Class<?> modelType);
}
