package dev.harmonia.core.type;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/** Parses Java-like type signatures into {@link TypeRef} values. */
public final class TypeSignatureParser {
    private static final List<String> PRIMITIVES =
            List.of("boolean", "byte", "short", "int", "long", "float", "double", "char", "void");
    private final Map<String, TypeRef> cache = new ConcurrentHashMap<>();

    public TypeRef parse(String signature) {
        String key = signature.trim();
        if (key.isEmpty()) {
            throw new IllegalArgumentException("type signature must not be blank");
        }
        return cache.computeIfAbsent(key, value -> new Parser(value).parse());
    }

    public int cacheSize() {
        return cache.size();
    }

    private static final class Parser {
        private final String input;
        private int offset;

        private Parser(String input) {
            this.input = input;
        }

        private TypeRef parse() {
            TypeRef type = type();
            whitespace();
            if (offset != input.length()) {
                throw error("unexpected type signature content");
            }
            return type;
        }

        private TypeRef type() {
            whitespace();
            TypeRef value;
            if (peek('?')) {
                offset++;
                whitespace();
                if (word("extends")) {
                    value = new TypeRef.Wildcard(
                            TypeRef.Wildcard.Bound.EXTENDS, Optional.of(type()));
                } else if (word("super")) {
                    value = new TypeRef.Wildcard(
                            TypeRef.Wildcard.Bound.SUPER, Optional.of(type()));
                } else {
                    value = new TypeRef.Wildcard(TypeRef.Wildcard.Bound.UNBOUNDED, Optional.empty());
                }
            } else {
                String name = name();
                if (PRIMITIVES.contains(name)) {
                    value = new TypeRef.Primitive(name);
                } else {
                    List<TypeRef> arguments = arguments();
                    value = typeVariable(name, arguments)
                            ? new TypeRef.TypeVariable(name, Optional.empty())
                            : new TypeRef.Declared(name, arguments);
                }
            }
            whitespace();
            while (peek('[')) {
                offset++;
                expect(']');
                value = new TypeRef.Array(value);
                whitespace();
            }
            return value;
        }

        private List<TypeRef> arguments() {
            whitespace();
            if (!peek('<')) {
                return List.of();
            }
            offset++;
            List<TypeRef> arguments = new ArrayList<>();
            do {
                arguments.add(type());
                whitespace();
                if (!peek(',')) {
                    break;
                }
                offset++;
            } while (true);
            expect('>');
            return List.copyOf(arguments);
        }

        private String name() {
            whitespace();
            int start = offset;
            while (offset < input.length()) {
                char current = input.charAt(offset);
                if (!Character.isJavaIdentifierPart(current) && current != '.' && current != '$') {
                    break;
                }
                offset++;
            }
            if (start == offset) {
                throw error("expected type name");
            }
            return input.substring(start, offset);
        }

        private boolean word(String expected) {
            whitespace();
            int end = offset + expected.length();
            if (end <= input.length()
                    && input.regionMatches(offset, expected, 0, expected.length())
                    && (end == input.length() || !Character.isJavaIdentifierPart(input.charAt(end)))) {
                offset = end;
                return true;
            }
            return false;
        }

        private void expect(char expected) {
            whitespace();
            if (!peek(expected)) {
                throw error("expected '" + expected + "'");
            }
            offset++;
        }

        private boolean peek(char expected) {
            return offset < input.length() && input.charAt(offset) == expected;
        }

        private void whitespace() {
            while (offset < input.length() && Character.isWhitespace(input.charAt(offset))) {
                offset++;
            }
        }

        private IllegalArgumentException error(String message) {
            return new IllegalArgumentException(message + " at offset " + offset + " in " + input);
        }

        private static boolean typeVariable(String name, List<TypeRef> arguments) {
            return arguments.isEmpty()
                    && name.indexOf('.') < 0
                    && name.indexOf('$') < 0
                    && !name.isEmpty()
                    && Character.isUpperCase(name.charAt(0))
                    && name.chars().allMatch(character -> Character.isUpperCase(character)
                            || Character.isDigit(character)
                            || character == '_');
        }
    }
}
