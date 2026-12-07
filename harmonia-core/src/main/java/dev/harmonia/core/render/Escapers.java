package dev.harmonia.core.render;

import java.util.Locale;

/** Context-specific escaping and URL safety checks used when writing rendered markup. */
public final class Escapers {
    private Escapers() {
    }

    public static String text(String value) {
        return value.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;");
    }

    public static String attribute(String value, char quote) {
        String escaped = text(value);
        if (quote == '\'' || quote == 0) {
            escaped = escaped.replace("'", "&#39;");
        }
        if (quote == '"' || quote == 0) {
            escaped = escaped.replace("\"", "&quot;");
        }
        return escaped;
    }

    public static String url(String value) {
        String trimmed = value.trim();
        String lower = trimmed.toLowerCase(Locale.ROOT);
        if (lower.startsWith("javascript:") || lower.startsWith("data:") || lower.startsWith("vbscript:")
                || trimmed.chars().anyMatch(Character::isISOControl)) {
            return "#";
        }
        return trimmed;
    }
}
