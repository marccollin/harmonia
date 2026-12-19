package dev.harmonia.core.validation;

import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.diagnostic.DiagnosticSeverity;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.type.CallableResolver;
import dev.harmonia.core.type.TypeRef;
import dev.harmonia.core.type.TypeSystem;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/** Checks expression structure and infers types from static model contracts. */
public final class ExpressionTypeValidator {
    private final TypeSystem types;
    private final CallableResolver calls;
    private final String owner;

    public ExpressionTypeValidator(TypeSystem types) {
        this(types, null);
    }

    public ExpressionTypeValidator(TypeSystem types, String owner) {
        this.types = Objects.requireNonNull(types, "types");
        this.calls = new CallableResolver(types);
        this.owner = owner;
    }

    /** Validates an expression in the supplied variable scope. */
    public TypeResult validate(Expression expression, TypeScope scope) {
        if (expression instanceof Expression.Literal literal) {
            return known(literalType(literal.value()));
        }
        if (expression instanceof Expression.Url url) {
            TypeResult value = validate(url.value(), scope);
            return value.state() == TypeResult.State.INVALID ? value
                    : value.state() == TypeResult.State.DYNAMIC ? value : TypeResult.valid(TypeSystem.STRING);
        }
        if (expression instanceof Expression.Variable variable) {
            Optional<TypeRef> type = scope.find(variable.name());
            if (type.isPresent()) {
                return known(type.orElseThrow());
            }
            return scope.complete()
                    ? invalid(
                            DiagnosticCode.UNKNOWN_VARIABLE,
                            "unknown variable '" + variable.name() + "'",
                            variable,
                            variable.name(),
                            null,
                            null,
                            null)
                    : TypeResult.dynamic(DynamicReason.INCOMPLETE_SCOPE);
        }
        if (expression instanceof Expression.Property property) {
            return property(property, scope);
        }
        if (expression instanceof Expression.Index index) {
            return index(index, scope);
        }
        if (expression instanceof Expression.Call call) {
            return call(call, scope);
        }
        if (expression instanceof Expression.Unary unary) {
            return unary(unary, scope);
        }
        if (expression instanceof Expression.Binary binary) {
            return binary(binary, scope);
        }
        if (expression instanceof Expression.Elvis elvis) {
            return elvis(elvis, scope);
        }
        return ternary((Expression.Ternary) expression, scope);
    }

    private TypeResult property(Expression.Property property, TypeScope scope) {
        TypeResult target = validate(property.target(), scope);
        if (target.state() == TypeResult.State.INVALID) {
            return target;
        }
        if (target.state() == TypeResult.State.DYNAMIC) {
            return target;
        }
        TypeRef targetType = target.type().orElseThrow();
        Optional<DynamicReason> dynamic = types.dynamicReason(targetType);
        if (dynamic.isPresent()) {
            return TypeResult.dynamic(dynamic.orElseThrow(), targetType);
        }
        Optional<TypeRef> result = types.property(targetType, property.name());
        if (result.isPresent()) {
            return known(result.orElseThrow());
        }
        Optional<DynamicReason> missing = types.missingContractReason(targetType);
        if (missing.isPresent()) {
            return TypeResult.dynamic(missing.orElseThrow(), targetType);
        }
        return invalid(
                DiagnosticCode.UNKNOWN_MEMBER,
                "unknown member '" + property.name() + "' on " + targetType.signature()
                        + root(property).map(value -> " from root '" + value + "'").orElse(""),
                property,
                property.name(),
                targetType.signature(),
                null,
                null);
    }

    private TypeResult index(Expression.Index index, TypeScope scope) {
        TypeResult target = validate(index.target(), scope);
        TypeResult key = validate(index.index(), scope);
        TypeResult failed = combinedFailure(target, key);
        if (failed != null) {
            return failed;
        }
        if (target.state() == TypeResult.State.DYNAMIC || key.state() == TypeResult.State.DYNAMIC) {
            return TypeResult.dynamic(
                    target.dynamicReason().or(key::dynamicReason).orElse(DynamicReason.DYNAMIC_INPUT));
        }
        TypeRef targetType = target.type().orElseThrow();
        TypeRef keyType = key.type().orElseThrow();
        Optional<DynamicReason> targetDynamic = types.dynamicReason(targetType);
        if (targetDynamic.isPresent()) {
            return TypeResult.dynamic(targetDynamic.orElseThrow(), targetType);
        }
        if (targetType instanceof TypeRef.Array || types.list(targetType) || types.characterSequence(targetType)) {
            if (!types.numeric(keyType)) {
                return invalidIndex(index, targetType, keyType, "numeric");
            }
            Optional<TypeRef> element = types.indexedElement(targetType);
            return element.map(this::known)
                    .orElseGet(() -> TypeResult.dynamic(DynamicReason.RAW_COLLECTION));
        }
        if (types.map(targetType)) {
            TypeRef.Declared map = (TypeRef.Declared) types.readable(targetType);
            if (map.arguments().size() != 2) {
                return TypeResult.dynamic(DynamicReason.RAW_MAP);
            }
            TypeRef expectedKey = types.readable(map.arguments().get(0));
            if (!types.isAssignable(expectedKey, keyType)) {
                return invalidIndex(index, targetType, keyType, expectedKey.signature());
            }
            return known(types.readable(map.arguments().get(1)));
        }
        List<TypeSystem.ResolvedMember> candidates = types.indexes(targetType);
        CallableResolver.Resolution resolution = calls.resolve(candidates, List.of(keyType));
        if (resolution.status() == CallableResolver.Status.FOUND) {
            return known(resolution.member().orElseThrow().returnType());
        }
        if (candidates.isEmpty() && types.missingContractReason(targetType).isPresent()) {
            return TypeResult.dynamic(DynamicReason.MISSING_STATIC_TYPE, targetType);
        }
        return invalidIndex(index, targetType, keyType, "compatible index");
    }

    private TypeResult call(Expression.Call call, TypeScope scope) {
        if (!(call.target() instanceof Expression.Property method)) {
            return invalid(
                    DiagnosticCode.INVALID_CALL,
                    "call target must be a visible method",
                    call,
                    "call",
                    null,
                    null,
                    null);
        }
        TypeResult target = validate(method.target(), scope);
        List<TypeResult> arguments = call.arguments().stream()
                .map(argument -> validate(argument, scope))
                .toList();
        List<ValidationDiagnostic> diagnostics = new ArrayList<>();
        if (target.state() == TypeResult.State.INVALID) {
            diagnostics.addAll(target.diagnostics());
        }
        for (TypeResult argument : arguments) {
            if (argument.state() == TypeResult.State.INVALID) {
                diagnostics.addAll(argument.diagnostics());
            }
        }
        if (!diagnostics.isEmpty()) {
            return TypeResult.invalid(diagnostics, null);
        }
        if (target.state() == TypeResult.State.DYNAMIC) {
            return target;
        }
        TypeRef targetType = target.type().orElseThrow();
        Optional<DynamicReason> targetDynamic = types.dynamicReason(targetType);
        if (targetDynamic.isPresent()) {
            return TypeResult.dynamic(targetDynamic.orElseThrow(), targetType);
        }
        if (method.name().equals("size")
                && arguments.isEmpty()
                && (types.collection(targetType)
                        || types.map(targetType)
                        || types.characterSequence(targetType))) {
            return TypeResult.valid(TypeSystem.INT);
        }
        if (method.name().equals("values") && arguments.isEmpty() && types.mapValues(targetType).isPresent()) {
            return TypeResult.valid(types.mapValues(targetType).orElseThrow());
        }
        if (method.name().equals("isEmpty") && arguments.isEmpty() && types.collection(targetType)) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }
        if (method.name().equals("contains")
                && arguments.size() == 1
                && types.collectionAccepts(targetType, arguments.get(0).type().orElse(new TypeRef.Dynamic("DYNAMIC_INPUT")))) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }
        if (method.name().equals("keySet") && arguments.isEmpty() && types.mapKeys(targetType).isPresent()) {
            return TypeResult.valid(types.mapKeys(targetType).orElseThrow());
        }
        if (method.name().equals("isEmpty") && arguments.isEmpty() && types.map(targetType)) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }
        if (method.name().equals("get")
                && arguments.size() == 1
                && types.mapKeyAccepts(targetType, arguments.get(0).type().orElse(new TypeRef.Dynamic("DYNAMIC_INPUT")))
                && types.mapValueType(targetType).isPresent()) {
            return TypeResult.valid(types.mapValueType(targetType).orElseThrow());
        }
        if (method.name().equals("containsValue")
                && arguments.size() == 1
                && types.mapValueAccepts(targetType, arguments.get(0).type().orElse(new TypeRef.Dynamic("DYNAMIC_INPUT")))) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }

        if (method.name().equals("containsKey")
                && arguments.size() == 1
                && types.mapKeyAccepts(targetType, arguments.get(0).type().orElse(new TypeRef.Dynamic("DYNAMIC_INPUT")))) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }

        List<TypeSystem.ResolvedMember> candidates = types.methods(targetType, method.name());
        if (arguments.stream().anyMatch(argument -> argument.state() == TypeResult.State.DYNAMIC)) {
            boolean matchingArity = candidates.stream()
                    .anyMatch(candidate -> candidate.argumentTypes().size() == arguments.size());
            return matchingArity
                    ? TypeResult.dynamic(DynamicReason.DYNAMIC_INPUT)
                    : invalidCall(call, method.name(), targetType, "compatible arguments");
        }
        List<TypeRef> argumentTypes =
                arguments.stream().map(argument -> argument.type().orElseThrow()).toList();
        CallableResolver.Resolution resolution = calls.resolve(candidates, argumentTypes);
        return switch (resolution.status()) {
            case FOUND -> known(resolution.member().orElseThrow().returnType());
            case NONE -> {
                if (candidates.isEmpty() && types.missingContractReason(targetType).isPresent()) {
                    yield TypeResult.dynamic(DynamicReason.MISSING_STATIC_TYPE, targetType);
                }
                yield invalidCall(call, method.name(), targetType, "compatible arguments");
            }
            case AMBIGUOUS -> invalidCall(call, method.name(), targetType, "unambiguous overload");
        };
    }

    private TypeResult unary(Expression.Unary unary, TypeScope scope) {
        TypeResult operand = validate(unary.operand(), scope);
        if (operand.state() != TypeResult.State.VALID) {
            return operand;
        }
        if (unary.operator().equals("not")) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }
        TypeRef type = operand.type().orElseThrow();
        return types.numeric(type)
                ? TypeResult.valid(type)
                : invalid(
                        DiagnosticCode.INVALID_OPERAND,
                        "operator '-' requires a numeric operand",
                        unary,
                        unary.operator(),
                        null,
                        "numeric",
                        type.signature());
    }

    private TypeResult binary(Expression.Binary binary, TypeScope scope) {
        TypeResult left = validate(binary.left(), scope);
        TypeResult right = validate(binary.right(), scope);
        TypeResult failed = combinedFailure(left, right);
        if (failed != null) {
            return failed;
        }
        if (binary.operator().equals("+")) {
            if (left.state() == TypeResult.State.DYNAMIC
                    || right.state() == TypeResult.State.DYNAMIC) {
                return TypeResult.dynamic(DynamicReason.DYNAMIC_INPUT);
            }

            boolean numeric = types.numeric(left.type().orElseThrow())
                    && types.numeric(right.type().orElseThrow());

            return TypeResult.valid(
                    numeric ? TypeSystem.BIG_DECIMAL : TypeSystem.STRING);
        }
        if (binary.operator().equals("and") || binary.operator().equals("or")
                || binary.operator().equals("==") || binary.operator().equals("!=")) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }
        if (left.state() == TypeResult.State.DYNAMIC || right.state() == TypeResult.State.DYNAMIC) {
            return TypeResult.dynamic(DynamicReason.DYNAMIC_INPUT);
        }
        TypeRef leftType = left.type().orElseThrow();
        TypeRef rightType = right.type().orElseThrow();
        if ((types.numeric(leftType) && types.numeric(rightType))
                || sameDeclaredType(leftType, rightType)) {
            return TypeResult.valid(TypeSystem.BOOLEAN);
        }
        return invalid(
                DiagnosticCode.INVALID_OPERAND,
                "operator '" + binary.operator() + "' requires compatible ordered operands",
                binary,
                binary.operator(),
                null,
                leftType.signature(),
                rightType.signature());
    }

    private TypeResult elvis(Expression.Elvis elvis, TypeScope scope) {
        if (elvis.left() instanceof Expression.Literal literal) {
            return literal.value() == null
                    ? validate(elvis.right(), scope)
                    : validate(elvis.left(), scope);
        }
        return merge(validate(elvis.left(), scope), validate(elvis.right(), scope));
    }

    private TypeResult ternary(Expression.Ternary ternary, TypeScope scope) {
        TypeResult condition = validate(ternary.condition(), scope);
        if (condition.state() == TypeResult.State.INVALID) {
            return condition;
        }
        if (ternary.condition() instanceof Expression.Literal literal) {
            return validate(truthyLiteral(literal.value()) ? ternary.whenTrue() : ternary.whenFalse(), scope);
        }
        return merge(validate(ternary.whenTrue(), scope), validate(ternary.whenFalse(), scope));
    }

    private TypeResult merge(TypeResult left, TypeResult right) {
        TypeResult failed = combinedFailure(left, right);
        if (failed != null) {
            return failed;
        }
        if (left.state() == TypeResult.State.DYNAMIC || right.state() == TypeResult.State.DYNAMIC) {
            return TypeResult.dynamic(DynamicReason.DYNAMIC_INPUT);
        }
        return types.commonType(left.type().orElseThrow(), right.type().orElseThrow())
                .map(TypeResult::valid)
                .orElseGet(() -> TypeResult.dynamic(DynamicReason.INCOMPATIBLE_BRANCHES));
    }

    private TypeResult known(TypeRef type) {
        Optional<DynamicReason> dynamic = types.dynamicReason(type);
        return dynamic.isPresent()
                ? TypeResult.dynamic(dynamic.orElseThrow(), type)
                : TypeResult.valid(types.readable(type));
    }

    private TypeResult invalidIndex(
            Expression.Index index, TypeRef target, TypeRef actual, String expected) {
        return invalid(
                DiagnosticCode.INVALID_INDEX,
                "invalid index for " + target.signature(),
                index.index(),
                "[]",
                target.signature(),
                expected,
                actual.signature());
    }

    private TypeResult invalidCall(
            Expression.Call call, String name, TypeRef target, String expected) {
        return invalid(
                DiagnosticCode.INVALID_CALL,
                "invalid or ambiguous call '" + name + "' on " + target.signature(),
                call.target(),
                name,
                target.signature(),
                expected,
                null);
    }

    private TypeResult invalid(
            DiagnosticCode code,
            String message,
            Expression expression,
            String subject,
            String target,
            String expected,
            String actual) {
        return TypeResult.invalid(new ValidationDiagnostic(
                code,
                DiagnosticSeverity.ERROR,
                message,
                expression.span(),
                Optional.ofNullable(owner),
                Optional.ofNullable(subject),
                List.of(),
                Optional.ofNullable(target),
                Optional.ofNullable(expected),
                Optional.ofNullable(actual)));
    }

    private static TypeResult combinedFailure(TypeResult... results) {
        List<ValidationDiagnostic> diagnostics = new ArrayList<>();
        for (TypeResult result : results) {
            if (result.state() == TypeResult.State.INVALID) {
                diagnostics.addAll(result.diagnostics());
            }
        }
        return diagnostics.isEmpty() ? null : TypeResult.invalid(diagnostics, null);
    }

    private static boolean sameDeclaredType(TypeRef left, TypeRef right) {
        return left instanceof TypeRef.Declared leftDeclared
                && right instanceof TypeRef.Declared rightDeclared
                && leftDeclared.name().equals(rightDeclared.name());
    }

    private static boolean truthyLiteral(Object value) {
        if (value == null || Boolean.FALSE.equals(value)) {
            return false;
        }
        return !(value instanceof String string) || !string.isEmpty();
    }

    private static TypeRef literalType(Object value) {
        if (value == null) {
            return TypeSystem.NULL;
        }
        if (value instanceof Boolean) {
            return TypeSystem.BOOLEAN;
        }
        if (value instanceof BigDecimal) {
            return TypeSystem.BIG_DECIMAL;
        }
        if (value instanceof String) {
            return TypeSystem.STRING;
        }
        return new TypeRef.Declared(value.getClass().getName(), List.of());
    }

    private static Optional<String> root(Expression expression) {
        if (expression instanceof Expression.Variable variable) {
            return Optional.of(variable.name());
        }
        if (expression instanceof Expression.Property property) {
            return root(property.target());
        }
        if (expression instanceof Expression.Index index) {
            return root(index.target());
        }
        if (expression instanceof Expression.Call call) {
            return root(call.target());
        }
        return Optional.empty();
    }
}
