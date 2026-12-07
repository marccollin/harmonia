package dev.harmonia.core.parser.message;

import dev.harmonia.api.render.RenderingException;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.List;

/** Parses localized message expressions and separates their top-level arguments. */
public final class MessageExpressionParser {
    public MessageExpression parse(String source) {
        return parse(source, new SourceSpan("<message>", 0, source.length(), 1, 1, 1, source.length() + 1));
    }

    public MessageExpression parse(String source, SourceSpan span) {
        String trimmed = source.trim();
        if (!trimmed.startsWith("#{") || !trimmed.endsWith("}")) {
            throw new RenderingException("Invalid message expression");
        }
        String body = trimmed.substring(2, trimmed.length() - 1).trim();
        int argumentsStart = topLevelOpeningParenthesis(body);
        String key = argumentsStart < 0 ? body : body.substring(0, argumentsStart).trim();
        if (!key.matches("[A-Za-z0-9][A-Za-z0-9_.-]*")) {
            throw new RenderingException("Invalid message key '" + key + "'");
        }
        if (argumentsStart < 0) {
            return new MessageExpression(key, List.of());
        }
        if (!body.endsWith(")")) {
            throw new RenderingException("Message arguments must end with ')'");
        }
        String arguments = body.substring(argumentsStart + 1, body.length() - 1);
        int sourceStart = source.indexOf(arguments, source.indexOf('(') + 1);
        return new MessageExpression(key, splitArguments(arguments, source, span, sourceStart));
    }

    private static int topLevelOpeningParenthesis(String value) {
        boolean quoted = false;
        boolean escaped = false;
        char quote = 0;
        for (int index = 0; index < value.length(); index++) {
            char character = value.charAt(index);
            if (quoted) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == quote) {
                    quoted = false;
                }
            } else if (character == '\'' || character == '"') {
                quoted = true;
                quote = character;
            } else if (character == '(') {
                return index;
            }
        }
        return -1;
    }

    private static List<MessageExpression.Argument> splitArguments(
            String source, String completeSource, SourceSpan container, int sourceStart) {
        if (source.isBlank()) {
            return List.of();
        }
        List<MessageExpression.Argument> arguments = new ArrayList<>();
        int start = 0;
        int parentheses = 0;
        int brackets = 0;
        int braces = 0;
        boolean quoted = false;
        boolean escaped = false;
        char quote = 0;
        for (int index = 0; index < source.length(); index++) {
            char character = source.charAt(index);
            if (quoted) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == quote) {
                    quoted = false;
                }
                continue;
            }
            if (character == '\'' || character == '"') {
                quoted = true;
                quote = character;
            } else if (character == '(') {
                parentheses++;
            } else if (character == ')') {
                parentheses--;
            } else if (character == '[') {
                brackets++;
            } else if (character == ']') {
                brackets--;
            } else if (character == '{') {
                braces++;
            } else if (character == '}') {
                braces--;
            } else if (character == ',' && parentheses == 0 && brackets == 0 && braces == 0) {
                addArgument(arguments, source, completeSource, start, index, container, sourceStart);
                start = index + 1;
            }
            if (parentheses < 0 || brackets < 0 || braces < 0) {
                throw new RenderingException("Unbalanced message argument");
            }
        }
        if (quoted || parentheses != 0 || brackets != 0 || braces != 0) {
            throw new RenderingException("Unbalanced message argument");
        }
        addArgument(arguments, source, completeSource, start, source.length(), container, sourceStart);
        return List.copyOf(arguments);
    }

    private static void addArgument(
            List<MessageExpression.Argument> arguments,
            String source,
            String completeSource,
            int start,
            int end,
            SourceSpan container,
            int sourceStart) {
        while (start < end && Character.isWhitespace(source.charAt(start))) {
            start++;
        }
        while (end > start && Character.isWhitespace(source.charAt(end - 1))) {
            end--;
        }
        String argument = source.substring(start, end);
        if (argument.isEmpty()) {
            throw new RenderingException("Message arguments cannot be empty");
        }
        arguments.add(new MessageExpression.Argument(
                argument, subspan(container, sourceStart + start, sourceStart + end, completeSource)));
    }

    private static SourceSpan subspan(
            SourceSpan container, int relativeStart, int relativeEnd, String completeSource) {
        int startLine = container.startLine();
        int startColumn = container.startColumn();
        for (int index = 0; index < relativeStart; index++) {
            if (completeSource.charAt(index) == '\n') {
                startLine++;
                startColumn = 1;
            } else {
                startColumn++;
            }
        }
        int endLine = startLine;
        int endColumn = startColumn;
        for (int index = relativeStart; index < relativeEnd; index++) {
            if (completeSource.charAt(index) == '\n') {
                endLine++;
                endColumn = 1;
            } else {
                endColumn++;
            }
        }
        return new SourceSpan(
                container.resourcePath(),
                container.startOffset() + relativeStart,
                container.startOffset() + relativeEnd,
                startLine,
                startColumn,
                endLine,
                endColumn);
    }
}
