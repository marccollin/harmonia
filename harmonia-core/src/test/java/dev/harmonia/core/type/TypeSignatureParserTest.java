package dev.harmonia.core.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import org.junit.jupiter.api.Test;

final class TypeSignatureParserTest {
    private final TypeSignatureParser parser = new TypeSignatureParser();

    @Test
    void parses_primitives_boxing_arrays_generics_wildcards_raw_types_and_variables() {
        assertEquals("int", parser.parse("int").signature());
        assertEquals("java.lang.Integer", parser.parse("java.lang.Integer").signature());
        assertEquals("example.Product[][]", parser.parse("example.Product[][]").signature());
        assertEquals(
                "java.util.Map<java.lang.String,java.util.List<? extends example.Product>>",
                parser.parse(" java.util.Map < java.lang.String, java.util.List<? extends example.Product> > ")
                        .signature());
        assertEquals("? super example.Product", parser.parse("? super example.Product").signature());
        assertEquals("java.util.List", parser.parse("java.util.List").signature());
        assertEquals("T", parser.parse("T").signature());
    }

    @Test
    void caches_and_rejects_trailing_input() {
        assertEquals(parser.parse("java.lang.String"), parser.parse("java.lang.String"));
        assertEquals(1, parser.cacheSize());
        assertThrows(IllegalArgumentException.class, () -> parser.parse("java.lang.String value"));
    }
}
