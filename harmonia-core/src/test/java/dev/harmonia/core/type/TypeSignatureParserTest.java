package dev.harmonia.core.type;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import java.util.Optional;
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
    void resolves_simple_names_of_well_known_jdk_types_inside_nested_arguments() {
        assertEquals(
                "java.util.Map<java.lang.String,java.util.List<example.Product>>",
                parser.parse("Map<String, List<example.Product>>").signature());
        assertEquals(
                "java.util.Map.Entry<java.lang.String,java.lang.Integer>",
                parser.parse("Map.Entry<String,Integer>").signature());
    }

    @Test
    void skips_type_use_annotations() {
        assertEquals(
                "java.util.Map<java.lang.String,java.util.List<example.Product>>",
                parser.parse("java.util.@a.Nn Map<@a.Nn java.lang.String, java.util.List<@a.Size(max = 3, msg = \"a)\") example.Product>>")
                        .signature());
        assertEquals("example.Outer.Inner[]", parser.parse("example.Outer.@a.Nn Inner @a.Nn []").signature());
    }

    @Test
    void parses_bounded_type_parameters_with_their_first_bound() {
        TypeRef declared = parser.parse("example.Ranked<T extends example.Item & java.io.Serializable, Item>");

        assertEquals(
                new TypeRef.TypeVariable("T", Optional.of(new TypeRef.Declared("example.Item", List.of()))),
                ((TypeRef.Declared) declared).arguments().get(0));
        assertEquals(
                new TypeRef.Declared("Item", List.of()), ((TypeRef.Declared) declared).arguments().get(1));
    }

    @Test
    void caches_and_rejects_trailing_input() {
        assertEquals(parser.parse("java.lang.String"), parser.parse("java.lang.String"));
        assertEquals(1, parser.cacheSize());
        assertThrows(IllegalArgumentException.class, () -> parser.parse("java.lang.String value"));
    }
}
