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
        int index = firstEscapable(value, 0, doubleQuote, singleQuote);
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

    private static int firstEscapable(String value, int from, boolean doubleQuote, boolean singleQuote) {
        int length = value.length();
        int index = from;
        while (index < length) {
            char c = value.charAt(index);
            // Every escapable character is at most '>', so one comparison skips letters and most text.
            if (c <= '>' && (c == '&' || c == '<' || c == '>' || (doubleQuote && c == '"')
                    || (singleQuote && c == '\''))) {
                break;
            }
            index++;
        }
        return index;
    }

    /** Writes {@code value} escaped for text content without building an intermediate string. */
    public static void appendText(Appendable output, String value) throws java.io.IOException {
        append(output, value, false, false);
    }

    /** Writes {@code value} escaped for an attribute delimited by {@code quote}. */
    public static void appendAttribute(Appendable output, String value, char quote) throws java.io.IOException {
        append(output, value, quote == '"' || quote == 0, quote == '\'' || quote == 0);
    }

    private static void append(Appendable output, String value, boolean doubleQuote, boolean singleQuote)
            throws java.io.IOException {
        int length = value.length();
        int start = 0;
        int index = firstEscapable(value, 0, doubleQuote, singleQuote);
        while (index < length) {
            if (index > start) {
                output.append(value, start, index);
            }
            output.append(replacement(value.charAt(index), doubleQuote, singleQuote));
            start = index + 1;
            index = firstEscapable(value, start, doubleQuote, singleQuote);
        }
        if (start == 0) {
            output.append(value);
        } else if (start < length) {
            output.append(value, start, length);
        }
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
