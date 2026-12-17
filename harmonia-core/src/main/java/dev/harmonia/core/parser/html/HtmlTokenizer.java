package dev.harmonia.core.parser.html;

import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** A deliberately strict tokenizer for the browser-readable subset Harmonia accepts. */
public final class HtmlTokenizer {
    private static final Set<String> RAW_TEXT = Set.of("script", "style", "textarea", "title");

    public List<Token> tokenize(SourceResource resource) {
        String source = resource.content();
        List<Token> tokens = new ArrayList<>();
        int cursor = 0;
        String rawTextElement = null;
        while (cursor < source.length()) {
            if (rawTextElement != null) {
                int end = indexOfClosingTag(source, rawTextElement, cursor);
                if (end < 0) {
                    throw error(resource, cursor, source.length(), "Unclosed raw-text element " + rawTextElement);
                }
                if (end > cursor) {
                    tokens.add(new Text(source.substring(cursor, end), span(resource, cursor, end)));
                }
                cursor = end;
                rawTextElement = null;
                continue;
            }
            if (!startsMarkup(source, cursor)) {
                int end = textEnd(source, cursor);
                tokens.add(new Text(source.substring(cursor, end), span(resource, cursor, end)));
                cursor = end;
            } else if (source.startsWith("<!--", cursor)) {
                int end = source.indexOf("-->", cursor + 4);
                if (end < 0) {
                    throw error(resource, cursor, source.length(), "Unterminated comment");
                }
                end += 3;
                tokens.add(new Comment(source.substring(cursor, end), span(resource, cursor, end)));
                cursor = end;
            } else if (startsDoctype(source, cursor)) {
                int end = source.indexOf('>', cursor + 2);
                if (end < 0) {
                    throw error(resource, cursor, source.length(), "Unterminated doctype");
                }
                end++;
                tokens.add(new Doctype(source.substring(cursor, end), span(resource, cursor, end)));
                cursor = end;
            } else if (source.startsWith("</", cursor)) {
                int end = source.indexOf('>', cursor + 2);
                if (end < 0) {
                    throw error(resource, cursor, source.length(), "Unterminated end tag");
                }
                String name = source.substring(cursor + 2, end).trim();
                if (!validName(name)) {
                    throw error(resource, cursor, end + 1, "Malformed end tag");
                }
                tokens.add(new EndTag(name, span(resource, cursor, end + 1)));
                cursor = end + 1;
            } else if (source.startsWith("<!", cursor) || source.startsWith("<?", cursor)) {
                throw error(resource, cursor, cursor + 2, "Unsupported markup declaration");
            } else {
                ParsedTag tag = startTag(resource, cursor);
                tokens.add(new StartTag(tag.name, tag.attributes, tag.selfClosing, span(resource, cursor, tag.end)));
                cursor = tag.end;
                if (RAW_TEXT.contains(tag.name.toLowerCase(Locale.ROOT)) && !tag.selfClosing) {
                    rawTextElement = tag.name;
                }
            }
        }
        return List.copyOf(tokens);
    }

    /** A '<' opens markup only before a letter, '/', '!' or '?'; otherwise it is plain text, as in browsers. */
    private static boolean startsMarkup(String source, int offset) {
        if (source.charAt(offset) != '<' || offset + 1 >= source.length()) {
            return false;
        }
        char next = source.charAt(offset + 1);
        return Character.isLetter(next) || next == '/' || next == '!' || next == '?';
    }

    /** Ends the text at the next markup, ignoring any '<' inside a closed ${...} or #{...} expression. */
    private static int textEnd(String source, int from) {
        int index = from;
        while (index < source.length()) {
            char c = source.charAt(index);
            if ((c == '$' || c == '#') && index + 1 < source.length() && source.charAt(index + 1) == '{') {
                int close = expressionEnd(source, index + 2);
                if (close >= 0) {
                    index = close + 1;
                    continue;
                }
            } else if (startsMarkup(source, index)) {
                break;
            }
            index++;
        }
        return index;
    }

    /** Returns the offset of the '}' closing an expression whose body starts at {@code from}, or -1. */
    private static int expressionEnd(String source, int from) {
        int depth = 1;
        for (int index = from; index < source.length(); index++) {
            char c = source.charAt(index);
            if (c == '\'' || c == '"') {
                index++;
                while (index < source.length() && source.charAt(index) != c) {
                    if (source.charAt(index) == '\\') {
                        index++;
                    }
                    index++;
                }
            } else if (c == '{') {
                depth++;
            } else if (c == '}' && --depth == 0) {
                return index;
            }
        }
        return -1;
    }

    private static ParsedTag startTag(SourceResource resource, int start) {
        String source = resource.content();
        int cursor = start + 1;
        int nameStart = cursor;
        while (cursor < source.length() && isNamePart(source.charAt(cursor))) {
            cursor++;
        }
        if (nameStart == cursor) {
            throw error(resource, start, Math.min(start + 1, source.length()), "Malformed start tag");
        }
        String name = source.substring(nameStart, cursor);
        List<AttributeNode> attributes = new ArrayList<>();
        boolean selfClosing = false;
        while (cursor < source.length()) {
            cursor = whitespace(source, cursor);
            if (cursor >= source.length()) {
                break;
            }
            if (source.charAt(cursor) == '>') {
                return new ParsedTag(name, attributes, selfClosing, cursor + 1);
            }
            if (source.charAt(cursor) == '/' && cursor + 1 < source.length() && source.charAt(cursor + 1) == '>') {
                selfClosing = true;
                return new ParsedTag(name, attributes, selfClosing, cursor + 2);
            }
            int attributeStart = cursor;
            while (cursor < source.length() && isNamePart(source.charAt(cursor))) {
                cursor++;
            }
            if (attributeStart == cursor) {
                throw error(resource, cursor, Math.min(cursor + 1, source.length()), "Malformed attribute");
            }
            String attributeName = source.substring(attributeStart, cursor);
            cursor = whitespace(source, cursor);
            String value = "";
            char quote = 0;
            int valueStart = cursor;
            int valueEnd = cursor;
            if (cursor < source.length() && source.charAt(cursor) == '=') {
                cursor = whitespace(source, cursor + 1);
                if (cursor >= source.length()) {
                    throw error(resource, attributeStart, cursor, "Missing attribute value");
                }
                if (source.charAt(cursor) == '"' || source.charAt(cursor) == '\'') {
                    quote = source.charAt(cursor++);
                    valueStart = cursor;
                    while (cursor < source.length() && source.charAt(cursor) != quote) {
                        cursor++;
                    }
                    if (cursor == source.length()) {
                        throw error(resource, attributeStart, cursor, "Unterminated attribute value");
                    }
                    valueEnd = cursor;
                    value = source.substring(valueStart, cursor++);
                } else {
                    valueStart = cursor;
                    while (cursor < source.length()
                            && !Character.isWhitespace(source.charAt(cursor))
                            && source.charAt(cursor) != '>') {
                        cursor++;
                    }
                    if (valueStart == cursor) {
                        throw error(resource, attributeStart, cursor, "Missing attribute value");
                    }
                    valueEnd = cursor;
                    value = source.substring(valueStart, cursor);
                }
            }
            attributes.add(new AttributeNode(
                    attributeName,
                    value,
                    quote,
                    span(resource, attributeStart, cursor),
                    span(resource, valueStart, valueEnd)));
        }
        throw error(resource, start, source.length(), "Unterminated start tag");
    }

    private static int indexOfClosingTag(String source, String name, int from) {
        String needle = "</" + name;
        int index = source.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT), from);
        while (index >= 0) {
            int after = index + needle.length();
            if (after < source.length() && (Character.isWhitespace(source.charAt(after)) || source.charAt(after) == '>')) {
                return index;
            }
            index = source.toLowerCase(Locale.ROOT).indexOf(needle.toLowerCase(Locale.ROOT), after);
        }
        return -1;
    }

    private static boolean startsDoctype(String source, int offset) {
        return source.regionMatches(true, offset, "<!doctype", 0, 9);
    }

    private static int whitespace(String source, int offset) {
        while (offset < source.length() && Character.isWhitespace(source.charAt(offset))) {
            offset++;
        }
        return offset;
    }

    private static boolean validName(String name) {
        if (name.isEmpty()) {
            return false;
        }
        for (int index = 0; index < name.length(); index++) {
            if (!isNamePart(name.charAt(index))) {
                return false;
            }
        }
        return true;
    }

    private static boolean isNamePart(char character) {
        return Character.isLetterOrDigit(character) || character == ':' || character == '-' || character == '_' || character == '.';
    }

    static SourceSpan span(SourceResource resource, int start, int end) {
        String source = resource.content();
        int startLine = 1;
        int startColumn = 1;
        int endLine = 1;
        int endColumn = 1;
        for (int index = 0; index < end; index++) {
            if (index == start) {
                startLine = endLine;
                startColumn = endColumn;
            }
            if (source.charAt(index) == '\n') {
                endLine++;
                endColumn = 1;
            } else {
                endColumn++;
            }
        }
        if (start == end) {
            startLine = endLine;
            startColumn = endColumn;
        }
        return new SourceSpan(resource.logicalPath(), start, end, startLine, startColumn, endLine, endColumn);
    }

    private static TemplateParseException error(SourceResource resource, int start, int end, String message) {
        return new TemplateParseException(DiagnosticCode.TEMPLATE_SYNTAX, message, span(resource, start, end));
    }

    public sealed interface Token permits StartTag, EndTag, Text, Comment, Doctype {
        SourceSpan span();
    }

    public record StartTag(String name, List<AttributeNode> attributes, boolean selfClosing, SourceSpan span)
            implements Token {
        public StartTag {
            attributes = List.copyOf(attributes);
        }
    }

    public record EndTag(String name, SourceSpan span) implements Token {
    }

    public record Text(String text, SourceSpan span) implements Token {
    }

    public record Comment(String text, SourceSpan span) implements Token {
    }

    public record Doctype(String text, SourceSpan span) implements Token {
    }

    private record ParsedTag(String name, List<AttributeNode> attributes, boolean selfClosing, int end) {
    }
}
