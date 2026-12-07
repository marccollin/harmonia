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

final class ExpressionTypeValidatorPropertyTest {
    private static final SourceSpan SPAN = new SourceSpan("component.html", 0, 80, 1, 1, 1, 81);
    private final TypeSignatureParser types = new TypeSignatureParser();
    private final ExpressionTypeValidator validator = new ExpressionTypeValidator(new TypeSystem(
            StaticTypeRegistry.of(List.of(
                    type("example.Product", property("name", "java.lang.String"), property("category", "example.Category")),
                    type("example.Category", property("label", "java.lang.String"))))));

    @Test
    void validates_literals_known_roots_and_nested_properties() {
        TypeScope scope = TypeScope.complete(Map.of("product", types.parse("example.Product")));

        assertEquals(TypeResult.State.VALID, validate("'literal'", scope).state());
        assertEquals("example.Product", validate("product", scope).type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("product.name", scope).type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("product.category.label", scope).type().orElseThrow().signature());
    }

    @Test
    void reports_unknown_roots_and_properties_at_the_precise_subject() {
        TypeScope scope = TypeScope.complete(Map.of("product", types.parse("example.Product")));

        TypeResult root = validate("missing.name", scope);
        TypeResult member = validate("product.name2", scope);

        assertEquals(DiagnosticCode.UNKNOWN_VARIABLE, root.diagnostics().get(0).code());
        assertEquals("missing", root.diagnostics().get(0).subjectName().orElseThrow());
        assertEquals(DiagnosticCode.UNKNOWN_MEMBER, member.diagnostics().get(0).code());
        assertEquals("name2", member.diagnostics().get(0).subjectName().orElseThrow());
        assertEquals("example.Product", member.diagnostics().get(0).targetType().orElseThrow());
    }

    @Test
    void preserves_object_and_dynamic_map_values_as_dynamic() {
        TypeScope scope = TypeScope.complete(Map.of(
                "dynamic", types.parse("java.lang.Object"),
                "values", types.parse("java.util.Map<java.lang.String,java.lang.Object>")));

        assertEquals(TypeResult.State.DYNAMIC, validate("dynamic.name2", scope).state());
        assertEquals(TypeResult.State.DYNAMIC, validate("values.name2", scope).state());
    }

    private TypeResult validate(String source, TypeScope scope) {
        return validator.validate(new ExpressionParser().parse(source, SPAN), scope);
    }

    private static StaticTypeContract type(String name, StaticMemberContract... members) {
        return new StaticTypeContract(name, List.of(members));
    }

    private static StaticMemberContract property(String name, String result) {
        return new StaticMemberContract(name, StaticMemberContract.Kind.PROPERTY, List.of(), result);
    }
}
