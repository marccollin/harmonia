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
    /** Simple names of well-known JDK types, resolved as {@code java.lang} or {@code java.util} would import them. */
    private static final Map<String, String> WELL_KNOWN = Map.ofEntries(
            Map.entry("Object", "java.lang.Object"),
            Map.entry("String", "java.lang.String"),
            Map.entry("CharSequence", "java.lang.CharSequence"),
            Map.entry("StringBuilder", "java.lang.StringBuilder"),
            Map.entry("StringBuffer", "java.lang.StringBuffer"),
            Map.entry("Boolean", "java.lang.Boolean"),
            Map.entry("Character", "java.lang.Character"),
            Map.entry("Byte", "java.lang.Byte"),
            Map.entry("Short", "java.lang.Short"),
            Map.entry("Integer", "java.lang.Integer"),
            Map.entry("Long", "java.lang.Long"),
            Map.entry("Float", "java.lang.Float"),
            Map.entry("Double", "java.lang.Double"),
            Map.entry("Iterable", "java.lang.Iterable"),
            Map.entry("Comparable", "java.lang.Comparable"),
            Map.entry("BigDecimal", "java.math.BigDecimal"),
            Map.entry("BigInteger", "java.math.BigInteger"),
            Map.entry("Collection", "java.util.Collection"),
            Map.entry("List", "java.util.List"),
            Map.entry("ArrayList", "java.util.ArrayList"),
            Map.entry("LinkedList", "java.util.LinkedList"),
            Map.entry("Set", "java.util.Set"),
            Map.entry("Map", "java.util.Map"),
            Map.entry("HashMap", "java.util.HashMap"),
            Map.entry("LinkedHashMap", "java.util.LinkedHashMap"),
            Map.entry("Map.Entry", "java.util.Map.Entry"),
            Map.entry("java.util.Map$Entry", "java.util.Map.Entry"));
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
            annotations();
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
                } else if (word("extends")) {
                    value = new TypeRef.TypeVariable(name, Optional.of(bounds()));
                } else {
                    List<TypeRef> arguments = arguments();
                    value = typeVariable(name, arguments)
                            ? new TypeRef.TypeVariable(name, Optional.empty())
                            : new TypeRef.Declared(WELL_KNOWN.getOrDefault(name, name), arguments);
                }
            }
            annotations();
            while (peek('[')) {
                offset++;
                expect(']');
                value = new TypeRef.Array(value);
                whitespace();
            }
            return value;
        }

        /** Reads {@code A & B & C} after {@code T extends}, keeping the first bound as the readable one. */
        private TypeRef bounds() {
            TypeRef first = type();
            whitespace();
            while (peek('&')) {
                offset++;
                type();
                whitespace();
            }
            return first;
        }

        /** Skips type-use annotations such as {@code @NonNull} or {@code @Size(max = 3)}, which carry no type. */
        private void annotations() {
            whitespace();
            while (peek('@')) {
                offset++;
                name();
                whitespace();
                if (peek('(')) {
                    skipParenthesized();
                }
                whitespace();
            }
        }

        private void skipParenthesized() {
            int depth = 0;
            char quote = 0;
            while (offset < input.length()) {
                char current = input.charAt(offset++);
                if (quote != 0) {
                    if (current == '\\') {
                        offset++;
                    } else if (current == quote) {
                        quote = 0;
                    }
                } else if (current == '"' || current == '\'') {
                    quote = current;
                } else if (current == '(') {
                    depth++;
                } else if (current == ')' && --depth == 0) {
                    return;
                }
            }
            throw error("unterminated annotation arguments");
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
            String name = input.substring(start, offset);
            if (name.endsWith(".") && peek('@')) {
                // javac prints an annotated member type as Outer.@A Inner
                annotations();
                return name + name();
            }
            return name;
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
