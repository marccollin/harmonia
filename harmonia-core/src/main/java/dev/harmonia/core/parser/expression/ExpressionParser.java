package dev.harmonia.core.parser.expression;

import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.source.SourceSpan;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;

/** Parses template expressions and caches trees by source text and location. */
public final class ExpressionParser {
    private final ConcurrentMap<ParseKey, Expression> parsedExpressions = new ConcurrentHashMap<>();

    public Expression parse(String expression, SourceSpan span) {
        return parsedExpressions.computeIfAbsent(
                new ParseKey(expression, span), key -> parseUncached(key.expression(), key.span()));
    }

    public void prepareInterpolations(String source, SourceSpan span) {
        int cursor = 0;
        while (cursor < source.length()) {
            int expressionStart = firstExpression(
                    source.indexOf("${", cursor), source.indexOf("@{", cursor));
            if (expressionStart < 0) {
                return;
            }
            int end = closingBrace(source, expressionStart + 2);
            if (end < 0) {
                return;
            }
            parse(source.substring(expressionStart, end + 1), span);
            cursor = end + 1;
        }
    }

    private Expression parseUncached(String expression, SourceSpan span) {
        int leading = 0;
        while (leading < expression.length() && Character.isWhitespace(expression.charAt(leading))) {
            leading++;
        }
        int trailing = expression.length();
        while (trailing > leading && Character.isWhitespace(expression.charAt(trailing - 1))) {
            trailing--;
        }
        String trimmed = expression.substring(leading, trailing);
        boolean delimited = (trimmed.startsWith("${") || trimmed.startsWith("@{")) && trimmed.endsWith("}");
        boolean url = trimmed.startsWith("@{") && trimmed.endsWith("}");
        int contentStart = leading + (delimited ? 2 : 0);
        int contentEnd = trailing - (delimited ? 1 : 0);
        while (contentStart < contentEnd && Character.isWhitespace(expression.charAt(contentStart))) {
            contentStart++;
        }
        while (contentEnd > contentStart && Character.isWhitespace(expression.charAt(contentEnd - 1))) {
            contentEnd--;
        }
        String content = expression.substring(contentStart, contentEnd);
        Parser parser = new Parser(content, expression, span, contentStart);
        Expression parsed = parser.expression(0);
        if (parser.current.kind != Kind.END) {
            throw parser.error("Unexpected token '" + parser.current.text + "'");
        }
        return url ? new Expression.Url(parsed, span) : parsed;
    }

    private static int closingBrace(String source, int start) {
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

    private static int firstExpression(int... candidates) {
        int first = -1;
        for (int candidate : candidates) {
            if (candidate >= 0 && (first < 0 || candidate < first)) {
                first = candidate;
            }
        }
        return first;
    }

    private record ParseKey(String expression, SourceSpan span) {
    }

    private enum Kind {
        IDENTIFIER, NUMBER, STRING, OPERATOR, LEFT_PAREN, RIGHT_PAREN, LEFT_BRACKET, RIGHT_BRACKET, COMMA, QUESTION, COLON, ELVIS, END
    }

    private record Token(Kind kind, String text, int start, int end) {
    }

    private static final class Parser {
        private final String input;
        private final String source;
        private final SourceSpan span;
        private final int baseOffset;
        private int offset;
        private Token current;

        private Parser(String input, String source, SourceSpan span, int baseOffset) {
            this.input = input;
            this.source = source;
            this.span = span;
            this.baseOffset = baseOffset;
            current = next();
        }

        private Expression expression(int minimumBinding) {
            Expression left = prefix();
            while (true) {
                if (current.kind == Kind.LEFT_PAREN) {
                    left = call(left);
                    continue;
                }
                if (current.kind == Kind.LEFT_BRACKET) {
                    advance();
                    Expression index = expression(0);
                    Token close = expect(Kind.RIGHT_BRACKET, "Expected ']'");
                    left = new Expression.Index(left, index, between(left.span(), close));
                    continue;
                }
                if (current.kind == Kind.OPERATOR && current.text.equals(".")) {
                    advance();
                    Token name = expect(Kind.IDENTIFIER, "Expected property name");
                    left = new Expression.Property(left, name.text, tokenSpan(name));
                    continue;
                }
                if (current.kind == Kind.ELVIS) {
                    if (1 < minimumBinding) {
                        return left;
                    }
                    Token operator = current;
                    advance();
                    Expression right = expression(2);
                    left = new Expression.Elvis(left, right, tokenSpan(operator));
                    continue;
                }
                if (current.kind == Kind.QUESTION) {
                    if (0 < minimumBinding) {
                        return left;
                    }
                    Token operator = current;
                    advance();
                    Expression whenTrue = expression(0);
                    expect(Kind.COLON, "Expected ':' in ternary expression");
                    Expression whenFalse = expression(0);
                    left = new Expression.Ternary(left, whenTrue, whenFalse, tokenSpan(operator));
                    continue;
                }
                int binding = binding(current);
                if (binding < minimumBinding) {
                    return left;
                }
                Token operatorToken = current;
                String operator = current.text;
                advance();
                Expression right = expression(binding + 1);
                left = new Expression.Binary(operator, left, right, tokenSpan(operatorToken));
            }
        }

        private Expression prefix() {
            Token token = current;
            advance();
            return switch (token.kind) {
                case IDENTIFIER -> switch (token.text) {
                    case "null" -> new Expression.Literal(null, tokenSpan(token));
                    case "true" -> new Expression.Literal(true, tokenSpan(token));
                    case "false" -> new Expression.Literal(false, tokenSpan(token));
                    case "not" -> {
                        Expression operand = expression(6);
                        yield new Expression.Unary("not", operand, tokenSpan(token));
                    }
                    // Interned: frame layers and parameter maps compare names by identity first.
                    default -> new Expression.Variable(token.text.intern(), tokenSpan(token));
                };
                case NUMBER -> new Expression.Literal(new BigDecimal(token.text), tokenSpan(token));
                case STRING -> new Expression.Literal(token.text, tokenSpan(token));
                case OPERATOR -> {
                    if (token.text.equals("-")) {
                        Expression operand = expression(6);
                        yield new Expression.Unary("-", operand, tokenSpan(token));
                    }
                    if (token.text.equals("not")) {
                        Expression operand = expression(6);
                        yield new Expression.Unary("not", operand, tokenSpan(token));
                    }
                    throw error("Expected expression");
                }
                case LEFT_PAREN -> {
                    Expression nested = expression(0);
                    expect(Kind.RIGHT_PAREN, "Expected ')'");
                    yield nested;
                }
                default -> throw error("Expected expression");
            };
        }

        private Expression call(Expression target) {
            advance();
            List<Expression> arguments = new ArrayList<>();
            if (current.kind != Kind.RIGHT_PAREN) {
                do {
                    arguments.add(expression(0));
                    if (current.kind != Kind.COMMA) {
                        break;
                    }
                    advance();
                } while (true);
            }
            Token close = expect(Kind.RIGHT_PAREN, "Expected ')'");
            return new Expression.Call(target, arguments, between(target.span(), close));
        }

        private int binding(Token token) {
            if (token.kind != Kind.OPERATOR) {
                return -1;
            }
            return switch (token.text) {
                case "or" -> 2;
                case "and" -> 3;
                case "==", "!=", "<", "<=", ">", ">=" -> 4;
                case "+" -> 5;
                default -> -1;
            };
        }

        private Token expect(Kind kind, String message) {
            if (current.kind != kind) {
                throw error(message);
            }
            Token value = current;
            advance();
            return value;
        }

        private void advance() {
            current = next();
        }

        private Token next() {
            while (offset < input.length() && Character.isWhitespace(input.charAt(offset))) {
                offset++;
            }
            if (offset >= input.length()) {
                return new Token(Kind.END, "", offset, offset);
            }
            int start = offset;
            char character = input.charAt(offset++);
            return switch (character) {
                case '(' -> new Token(Kind.LEFT_PAREN, "(", start, offset);
                case ')' -> new Token(Kind.RIGHT_PAREN, ")", start, offset);
                case '[' -> new Token(Kind.LEFT_BRACKET, "[", start, offset);
                case ']' -> new Token(Kind.RIGHT_BRACKET, "]", start, offset);
                case ',' -> new Token(Kind.COMMA, ",", start, offset);
                case '?' -> {
                    if (peek(':')) {
                        offset++;
                        yield new Token(Kind.ELVIS, "?:", start, offset);
                    }
                    yield new Token(Kind.QUESTION, "?", start, offset);
                }
                case ':' -> new Token(Kind.COLON, ":", start, offset);
                case '\'', '"' -> string(character, start);
                default -> token(character, start);
            };
        }

        private Token token(char first, int start) {
            if (Character.isDigit(first)) {
                while (offset < input.length()
                        && (Character.isDigit(input.charAt(offset)) || input.charAt(offset) == '.')) {
                    offset++;
                }
                return new Token(Kind.NUMBER, input.substring(start, offset), start, offset);
            }
            if (Character.isLetter(first) || first == '_') {
                while (offset < input.length()
                        && (Character.isLetterOrDigit(input.charAt(offset)) || input.charAt(offset) == '_')) {
                    offset++;
                }
                String word = input.substring(start, offset);
                return (word.equals("and") || word.equals("or") || word.equals("not"))
                        ? new Token(Kind.OPERATOR, word, start, offset)
                        : new Token(Kind.IDENTIFIER, word, start, offset);
            }
            if ("+-<>=!.".indexOf(first) >= 0) {
                String operator = String.valueOf(first);
                if ((first == '<' || first == '>' || first == '=' || first == '!')
                        && peek('=')) {
                    operator += input.charAt(offset++);
                }
                return new Token(Kind.OPERATOR, operator, start, offset);
            }
            throw error("Unexpected character '" + first + "'");
        }

        private Token string(char quote, int start) {
            StringBuilder text = new StringBuilder();
            boolean escaped = false;
            while (offset < input.length()) {
                char character = input.charAt(offset++);
                if (escaped) {
                    text.append(switch (character) {
                        case 'n' -> '\n';
                        case 'r' -> '\r';
                        case 't' -> '\t';
                        default -> character;
                    });
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == quote) {
                    return new Token(Kind.STRING, text.toString(), start, offset);
                } else {
                    text.append(character);
                }
            }
            throw error("Unterminated string literal");
        }

        private boolean peek(char expected) {
            return offset < input.length() && input.charAt(offset) == expected;
        }

        private ExpressionParseException error(String message) {
            return new ExpressionParseException(message, span);
        }

        private SourceSpan tokenSpan(Token token) {
            return subspan(token.start, token.end);
        }

        private SourceSpan between(SourceSpan start, Token end) {
            return new SourceSpan(
                    span.resourcePath(),
                    start.startOffset(),
                    subspan(end.start, end.end).endOffset(),
                    start.startLine(),
                    start.startColumn(),
                    subspan(end.start, end.end).endLine(),
                    subspan(end.start, end.end).endColumn());
        }

        private SourceSpan subspan(int start, int end) {
            int absoluteStart = span.startOffset() + baseOffset + start;
            int absoluteEnd = span.startOffset() + baseOffset + end;
            int line = span.startLine();
            int column = span.startColumn();
            for (int index = 0; index < baseOffset + start; index++) {
                if (source.charAt(index) == '\n') {
                    line++;
                    column = 1;
                } else {
                    column++;
                }
            }
            int endLine = line;
            int endColumn = column;
            for (int index = baseOffset + start; index < baseOffset + end; index++) {
                if (source.charAt(index) == '\n') {
                    endLine++;
                    endColumn = 1;
                } else {
                    endColumn++;
                }
            }
            return new SourceSpan(
                    span.resourcePath(), absoluteStart, absoluteEnd, line, column, endLine, endColumn);
        }
    }
}
