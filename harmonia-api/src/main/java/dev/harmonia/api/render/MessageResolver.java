package dev.harmonia.api.render;

import java.util.List;
import java.util.Locale;
import java.util.Optional;

/** Resolves a message key and formats it for the active locale. */
@FunctionalInterface
public interface MessageResolver {
    /** Resolver that reports every key as missing. */
    MessageResolver NONE = (key, arguments, locale) -> Optional.empty();

    /**
     * Resolves a message.
     *
     * @param key message key from the template
     * @param arguments evaluated template arguments
     * @param locale locale selected for this render
     * @return the formatted message, or empty if the key is not available
     */
    Optional<String> resolve(String key, List<?> arguments, Locale locale);
}
