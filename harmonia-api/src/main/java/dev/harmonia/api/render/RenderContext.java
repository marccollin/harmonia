package dev.harmonia.api.render;

import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;

/**
 * Values and policies used while rendering one template or component.
 *
 * <p>The variable map is copied when the context is created. Use the {@code with} methods to
 * derive a context with a different locale or message resolver.
 */
public record RenderContext(
        Map<String, Object> variables,
        Locale locale,
        UnresolvedValuePolicy unresolvedValuePolicy,
        RenderDiagnosticSink diagnosticSink,
        MessageResolver messageResolver) {

    public RenderContext {
        Objects.requireNonNull(variables, "variables");
        Objects.requireNonNull(locale, "locale");
        Objects.requireNonNull(unresolvedValuePolicy, "unresolvedValuePolicy");
        Objects.requireNonNull(diagnosticSink, "diagnosticSink");
        Objects.requireNonNull(messageResolver, "messageResolver");
        variables = java.util.Collections.unmodifiableMap(new LinkedHashMap<>(variables));
    }

    public RenderContext(
            Map<String, Object> variables,
            Locale locale,
            UnresolvedValuePolicy unresolvedValuePolicy,
            RenderDiagnosticSink diagnosticSink) {
        this(variables, locale, unresolvedValuePolicy, diagnosticSink, MessageResolver.NONE);
    }

    /** Creates a context that fails when a template references a missing value. */
    public static RenderContext strict(Map<String, ?> variables) {
        Objects.requireNonNull(variables, "variables");
        for (String name : variables.keySet()) {
            Objects.requireNonNull(name, "variable name");
        }
        // The canonical constructor copies the variables; this only checks the names, without a second copy.
        @SuppressWarnings("unchecked")
        Map<String, Object> values = (Map<String, Object>) variables;
        return new RenderContext(
                values, Locale.ROOT, UnresolvedValuePolicy.THROW, RenderDiagnosticSink.NO_OP, MessageResolver.NONE);
    }

    /** Returns a copy of this context that uses {@code value} for message lookup and formatting. */
    public RenderContext withLocale(Locale value) {
        return new RenderContext(variables, value, unresolvedValuePolicy, diagnosticSink, messageResolver);
    }

    /** Returns a copy of this context that resolves message expressions through {@code value}. */
    public RenderContext withMessageResolver(MessageResolver value) {
        return new RenderContext(variables, locale, unresolvedValuePolicy, diagnosticSink, value);
    }
}
