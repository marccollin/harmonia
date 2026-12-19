package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.render.RenderFrame;
import dev.harmonia.core.source.SourceSpan;
import dev.harmonia.core.type.TypeSignatureParser;
import dev.harmonia.core.type.TypeSystem;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

final class ExpressionTypeValidatorCallTest {
    private static final SourceSpan SPAN = new SourceSpan("call.html", 0, 80, 1, 1, 1, 81);
    private final TypeSignatureParser parser = new TypeSignatureParser();
    private final ExpressionTypeValidator validator = new ExpressionTypeValidator(new TypeSystem(
            StaticTypeRegistry.of(List.of(new StaticTypeContract(
                    "example.Formatter",
                    List.of(
                            method("format", "java.lang.String", "java.lang.String"),
                            method("choose", "java.lang.String", "java.lang.CharSequence"),
                            method("choose", "java.lang.String", "java.lang.String"),
                            method("ambiguous", "java.lang.String", "java.io.Serializable"),
                            method("ambiguous", "java.lang.String", "java.lang.Comparable")))))));

    @Test
    void validates_builtin_size_exposed_methods_and_argument_compatibility() {
        TypeScope scope = TypeScope.complete(Map.of(
                "items", parser.parse("java.util.List<java.lang.String>"),
                "formatter", parser.parse("example.Formatter")));

        assertEquals("int", validate("items.size()", scope).type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("formatter.format('x')", scope).type().orElseThrow().signature());
        assertEquals("java.lang.String", validate("formatter.choose('x')", scope).type().orElseThrow().signature());
        assertEquals(DiagnosticCode.INVALID_CALL, validate("formatter.format(1)", scope).diagnostics().get(0).code());
        assertEquals(DiagnosticCode.INVALID_CALL, validate("formatter.hidden()", scope).diagnostics().get(0).code());
    }

    @Test
    void rejects_equally_specific_ambiguous_overloads() {
        TypeScope scope = TypeScope.complete(Map.of("formatter", parser.parse("example.Formatter")));
        assertEquals(
                DiagnosticCode.INVALID_CALL,
                validate("formatter.ambiguous('x')", scope).diagnostics().get(0).code());
    }

    @Test
    void runtime_uses_the_same_deterministic_candidate_selection() {
        var accessor = new dev.harmonia.api.access.ModelAccessor() {
            @Override public Class<?> modelType() { return Formatter.class; }
            @Override public List<dev.harmonia.api.access.AccessMember> members() {
                return List.of(
                        new dev.harmonia.api.access.AccessMember(
                                0, "choose", dev.harmonia.api.access.AccessMember.Kind.METHOD,
                                List.of("java.lang.CharSequence"), "java.lang.String"),
                        new dev.harmonia.api.access.AccessMember(
                                1, "choose", dev.harmonia.api.access.AccessMember.Kind.METHOD,
                                List.of("java.lang.String"), "java.lang.String"));
            }
            @Override public dev.harmonia.api.access.AccessResult read(Object target, int memberId) {
                return dev.harmonia.api.access.AccessResult.unresolved();
            }
            @Override public dev.harmonia.api.access.AccessResult invoke(
                    Object target, int memberId, Object[] arguments) {
                return dev.harmonia.api.access.AccessResult.resolved(memberId);
            }
            @Override public dev.harmonia.api.access.AccessResult index(Object target, Object index) {
                return dev.harmonia.api.access.AccessResult.unresolved();
            }
        };
        ExpressionEvaluator evaluator = new ExpressionEvaluator(
                modelType -> modelType == Formatter.class
                        ? java.util.Optional.of(accessor)
                        : java.util.Optional.empty());

        var result = evaluator.evaluateValueForRendering(
                new ExpressionParser().parse("formatter.choose('x')", SPAN),
                new RenderFrame(Map.of("formatter", new Formatter())));

        assertEquals(1, result);
    }

    private TypeResult validate(String source, TypeScope scope) {
        return validator.validate(new ExpressionParser().parse(source, SPAN), scope);
    }

    private static StaticMemberContract method(String name, String result, String argument) {
        return new StaticMemberContract(name, StaticMemberContract.Kind.METHOD, List.of(argument), result);
    }

    private static final class Formatter {
    }
}
