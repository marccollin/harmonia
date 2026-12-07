package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.source.SourceSpan;
import dev.harmonia.core.type.TypeSignatureParser;
import dev.harmonia.core.type.TypeSystem;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ExpressionTypeValidatorIndexTest {
    private static final SourceSpan SPAN = new SourceSpan("index.html", 0, 50, 1, 1, 1, 51);
    private final TypeSignatureParser parser = new TypeSignatureParser();
    private final ExpressionTypeValidator validator = new ExpressionTypeValidator(new TypeSystem(
            StaticTypeRegistry.of(List.of(new StaticTypeContract(
                    "example.Catalog",
                    List.of(new StaticMemberContract(
                            "[]", StaticMemberContract.Kind.INDEX, List.of("java.lang.String"), "example.Product")))))));

    @Test
    void validates_array_list_string_map_and_custom_indexes_without_bounds_assumptions() {
        TypeScope scope = TypeScope.complete(Map.of(
                "array", parser.parse("example.Product[]"),
                "list", parser.parse("java.util.List<example.Product>"),
                "word", parser.parse("java.lang.String"),
                "map", parser.parse("java.util.Map<java.lang.String,example.Product>"),
                "catalog", parser.parse("example.Catalog")));

        assertEquals("example.Product", validate("array[999]", scope).type().orElseThrow().signature());
        assertEquals("example.Product", validate("list[0]", scope).type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("word[2]", scope).type().orElseThrow().signature());
        assertEquals("example.Product", validate("map['featured']", scope).type().orElseThrow().signature());
        assertEquals("example.Product", validate("catalog['featured']", scope).type().orElseThrow().signature());
    }

    @Test
    void rejects_invalid_keys_and_keeps_raw_collections_dynamic() {
        TypeScope scope = TypeScope.complete(Map.of(
                "list", parser.parse("java.util.List<example.Product>"),
                "map", parser.parse("java.util.Map<java.lang.Integer,example.Product>"),
                "raw", parser.parse("java.util.List")));

        assertEquals(DiagnosticCode.INVALID_INDEX, validate("list['x']", scope).diagnostics().get(0).code());
        assertEquals(DiagnosticCode.INVALID_INDEX, validate("map['x']", scope).diagnostics().get(0).code());
        assertEquals(TypeResult.State.DYNAMIC, validate("raw[0]", scope).state());
    }

    private TypeResult validate(String source, TypeScope scope) {
        return validator.validate(new ExpressionParser().parse(source, SPAN), scope);
    }
}
