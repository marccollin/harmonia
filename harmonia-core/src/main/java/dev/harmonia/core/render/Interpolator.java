package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.render.PreparedPrograms.Interpolation;
import dev.harmonia.core.render.PreparedPrograms.InterpolationPart;
import dev.harmonia.core.render.PreparedPrograms.InterpolationText;
import dev.harmonia.core.render.PreparedPrograms.InterpolationValue;
import dev.harmonia.core.source.SourceSpan;

/** Renders text containing {@code ${}}, {@code @{}} and {@code #{}} expressions. */
public final class Interpolator {
    private final ValueResolver resolver;

    Interpolator(ValueResolver resolver) {
        this.resolver = resolver;
    }

    String interpolate(
            String source, SourceSpan span, RenderFrame frame, RenderContext context,
            boolean attribute, boolean raw, Interpolation prepared) {
        if (prepared != null) {
            StringBuilder rendered = new StringBuilder(prepared.capacity());
            for (InterpolationPart part : prepared.parts()) {
                if (part instanceof InterpolationText text) {
                    rendered.append(text.text());
                } else {
                    InterpolationValue expression = (InterpolationValue) part;
                    String text = ExpressionEvaluator.string(resolver.value(expression.value(), frame, context));
                    if (expression.url()) {
                        text = Escapers.url(text);
                    }
                    rendered.append(raw || attribute ? text : Escapers.text(text));
                }
            }
            return rendered.toString();
        }
        StringBuilder rendered = new StringBuilder();
        int cursor = 0;
        while (cursor < source.length()) {
            int value = source.indexOf("${", cursor);
            int url = source.indexOf("@{", cursor);
            int message = source.indexOf("#{", cursor);
            int start = firstExpression(value, url, message);
            if (start < 0) {
                rendered.append(source, cursor, source.length());
                break;
            }
            rendered.append(source, cursor, start);
            int end = closingBrace(source, start + 2);
            if (end < 0) {
                throw new RenderingException(span.resourcePath() + ":" + span.startLine() + ":" + span.startColumn() + ": Unterminated expression");
            }
            String expression = source.substring(start, end + 1);
            Object result = resolver.value(expression, span, frame, context);
            String text = ExpressionEvaluator.string(result);
            if (source.charAt(start) == '@') {
                text = Escapers.url(text);
            }
            rendered.append(raw || attribute ? text : Escapers.text(text));
            cursor = end + 1;
        }
        return rendered.toString();
    }

    static boolean hasExpression(String source) {
        return source.contains("${") || source.contains("@{") || source.contains("#{");
    }

    static int closingBrace(String source, int start) {
        boolean quoted = false;
        char quote = 0;
        boolean escaped = false;
        int nested = 0;
        for (int index = start; index < source.length(); index++) {
            char character = source.charAt(index);
            if (quoted) {
                if (escaped) escaped = false;
                else if (character == '\\') escaped = true;
                else if (character == quote) quoted = false;
            } else if (character == '\'' || character == '"') {
                quoted = true;
                quote = character;
            } else if ((character == '$' || character == '@' || character == '#')
                    && index + 1 < source.length()
                    && source.charAt(index + 1) == '{') {
                nested++;
                index++;
            } else if (character == '}') {
                if (nested == 0) {
                    return index;
                }
                nested--;
            }
        }
        return -1;
    }

    static int firstExpression(int... candidates) {
        int first = -1;
        for (int candidate : candidates) {
            if (candidate >= 0 && (first < 0 || candidate < first)) {
                first = candidate;
            }
        }
        return first;
    }

    static boolean isDelimited(String source) {
        String trimmed = source.trim();
        return (trimmed.startsWith("${") || trimmed.startsWith("@{") || trimmed.startsWith("#{"))
                && trimmed.endsWith("}");
    }

    static boolean isExpression(String source) {
        String trimmed = source.trim();
        return trimmed.startsWith("${") || trimmed.startsWith("@{") || trimmed.startsWith("#{");
    }

    /** True when {@code source} is exactly one expression, as opposed to text mixing several. */
    public static boolean isSingleExpression(String source) {
        String trimmed = source.trim();
        return isExpression(trimmed) && closingBrace(trimmed, 2) == trimmed.length() - 1;
    }
}
