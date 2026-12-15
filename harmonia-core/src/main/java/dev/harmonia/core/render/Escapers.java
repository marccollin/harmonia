package dev.harmonia.core.render;

import java.util.Locale;

/** Context-specific escaping and URL safety checks used when writing rendered markup. */
public final class Escapers {
    private Escapers() {
    }

    public static String text(String value) {
        return escape(value, false, false);
    }

    public static String attribute(String value, char quote) {
        return escape(value, quote == '"' || quote == 0, quote == '\'' || quote == 0);
    }

    /** Escapes in a single pass and returns {@code value} itself when nothing needs escaping. */
    private static String escape(String value, boolean doubleQuote, boolean singleQuote) {
        int length = value.length();
        int index = 0;
        while (index < length && replacement(value.charAt(index), doubleQuote, singleQuote) == null) {
            index++;
        }
        if (index == length) {
            return value;
        }
        StringBuilder escaped = new StringBuilder(length + 16).append(value, 0, index);
        for (; index < length; index++) {
            char c = value.charAt(index);
            String replacement = replacement(c, doubleQuote, singleQuote);
            if (replacement == null) {
                escaped.append(c);
            } else {
                escaped.append(replacement);
            }
        }
        return escaped.toString();
    }

    private static String replacement(char c, boolean doubleQuote, boolean singleQuote) {
        return switch (c) {
            case '&' -> "&amp;";
            case '<' -> "&lt;";
            case '>' -> "&gt;";
            case '"' -> doubleQuote ? "&quot;" : null;
            case '\'' -> singleQuote ? "&#39;" : null;
            default -> null;
        };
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
