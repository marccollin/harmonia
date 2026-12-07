package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.source.SourceSpan;
import dev.harmonia.core.type.TypeSignatureParser;
import dev.harmonia.core.type.TypeSystem;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ExpressionTypeValidatorOperatorTest {
    private static final SourceSpan SPAN = new SourceSpan("operators.html", 0, 100, 1, 1, 1, 101);
    private final TypeSignatureParser parser = new TypeSignatureParser();
    private final ExpressionTypeValidator validator =
            new ExpressionTypeValidator(new TypeSystem(StaticTypeRegistry.empty()));
    private final TypeScope scope = TypeScope.complete(Map.of(
            "text", parser.parse("java.lang.String"),
            "number", parser.parse("int"),
            "other", parser.parse("long"),
            "dynamic", parser.parse("java.lang.Object")));

    @Test
    void matches_runtime_truthiness_concatenation_equality_comparisons_and_negation() {
        assertEquals("java.lang.String", validate("number + text").type().orElseThrow().signature());
        assertEquals("boolean", validate("not text").type().orElseThrow().signature());
        assertEquals("boolean", validate("text and number").type().orElseThrow().signature());
        assertEquals("boolean", validate("text or number").type().orElseThrow().signature());
        assertEquals("boolean", validate("text == number").type().orElseThrow().signature());
        assertEquals("boolean", validate("number < other").type().orElseThrow().signature());
        assertEquals("int", validate("-number").type().orElseThrow().signature());
    }

    @Test
    void validates_elvis_and_ternary_merges_and_rejects_invalid_operands() {
        assertEquals("java.lang.String", validate("null ?: text").type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("number ? text : 'fallback'").type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("true ? text : missing.name").type().orElseThrow().signature());
        assertEquals(TypeResult.State.DYNAMIC, validate("number ? text : number").state());
        assertEquals(DiagnosticCode.INVALID_OPERAND, validate("-text").diagnostics().get(0).code());
        assertEquals(DiagnosticCode.INVALID_OPERAND, validate("text < number").diagnostics().get(0).code());
    }

    private TypeResult validate(String source) {
        return validator.validate(new ExpressionParser().parse(source, SPAN), scope);
    }
}
