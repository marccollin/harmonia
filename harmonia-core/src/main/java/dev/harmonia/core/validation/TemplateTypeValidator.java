package dev.harmonia.core.validation;

import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.ast.template.TextNode;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.diagnostic.DiagnosticSeverity;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.parser.message.MessageExpression;
import dev.harmonia.core.parser.message.MessageExpressionParser;
import dev.harmonia.core.source.SourceSpan;
import dev.harmonia.core.type.TypeRef;
import dev.harmonia.core.type.TypeSystem;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;

/** Performs static expression and model-type validation for template trees. */
public final class TemplateTypeValidator {
    private final TypeSystem types;
    private final Map<String, ComponentContract> componentsByPath;
    private final Map<String, ComponentContract> componentsByName;
    private final Map<String, TemplateEntryPointContract> entryPoints;
    private final ExpressionParser expressions = new ExpressionParser();
    private final MessageExpressionParser messages = new MessageExpressionParser();

    public TemplateTypeValidator(
            StaticTypeRegistry staticTypes,
            List<ComponentContract> components,
            List<TemplateEntryPointContract> entryPoints) {
        types = new TypeSystem(staticTypes);
        Map<String, ComponentContract> byPath = new LinkedHashMap<>();
        Map<String, ComponentContract> byName = new LinkedHashMap<>();
        for (ComponentContract component : components.stream()
                .sorted(Comparator.comparing(ComponentContract::name))
                .toList()) {
            byPath.putIfAbsent(component.templatePath(), component);
            byName.put(component.name(), component);
        }
        componentsByPath = Map.copyOf(byPath);
        componentsByName = Map.copyOf(byName);
        Map<String, TemplateEntryPointContract> indexedEntryPoints = new LinkedHashMap<>();
        for (TemplateEntryPointContract entryPoint : entryPoints.stream()
                .sorted(Comparator.comparing(TemplateEntryPointContract::templatePath))
                .toList()) {
            TemplateEntryPointContract previous =
                    indexedEntryPoints.putIfAbsent(entryPoint.templatePath(), entryPoint);
            if (previous != null) {
                throw new IllegalArgumentException(
                        "duplicate template entry point for " + entryPoint.templatePath());
            }
        }
        this.entryPoints = Map.copyOf(indexedEntryPoints);
    }

    public TemplateValidationResult validate(List<Template> templates) {
        Accumulator accumulator = new Accumulator();
        for (Template template : templates.stream()
                .sorted(Comparator.comparing(value -> value.resource().logicalPath()))
                .toList()) {
            ScopeOwner owner = rootScope(template.resource().logicalPath());
            validateNodes(template.nodes(), owner.scope(), owner.name(), accumulator);
        }
        List<ValidationDiagnostic> diagnostics = accumulator.diagnostics.stream()
                .sorted(Comparator.comparing((ValidationDiagnostic value) -> value.span().resourcePath())
                        .thenComparingInt(value -> value.span().startOffset())
                        .thenComparing(value -> value.code().name())
                        .thenComparing(value -> value.subjectName().orElse("")))
                .toList();
        return new TemplateValidationResult(diagnostics, accumulator.coverage);
    }

    /** The type system used for validation, shared with the compiled-renderer generator. */
    public TypeSystem types() {
        return types;
    }

    /**
     * The declared types of the root variables of the template at {@code path}, from its component parameters
     * or its entry point; empty when the template has neither, so its roots are not statically known.
     */
    public Optional<Map<String, TypeRef>> rootTypes(String path) {
        Map<String, TypeRef> roots = declaredRoots(path);
        return roots == null ? Optional.empty() : Optional.of(Map.copyOf(roots));
    }

    private ScopeOwner rootScope(String path) {
        Map<String, TypeRef> roots = declaredRoots(path);
        if (roots == null) {
            return new ScopeOwner(TypeScope.incomplete(Map.of()), path);
        }
        ComponentContract component = componentsByPath.get(path);
        return new ScopeOwner(TypeScope.complete(roots),
                component != null ? component.name() : entryPoints.get(path).modelType());
    }

    /** Root types from the component parameters or the entry point of {@code path}, or null when it has neither. */
    private Map<String, TypeRef> declaredRoots(String path) {
        Map<String, TypeRef> roots = new LinkedHashMap<>();
        ComponentContract component = componentsByPath.get(path);
        if (component != null) {
            for (ParameterContract parameter : component.parameters()) {
                roots.put(parameter.name(), types.parse(parameter.typeSignature()));
            }
            return roots;
        }
        TemplateEntryPointContract entryPoint = entryPoints.get(path);
        if (entryPoint == null) {
            return null;
        }
        entryPoint.roots().forEach(root -> roots.put(root.name(), types.parse(root.typeSignature())));
        return roots;
    }

    private void validateNodes(
            List<TemplateNode> nodes,
            TypeScope scope,
            String owner,
            Accumulator accumulator) {
        for (TemplateNode node : nodes) {
            if (node instanceof TextNode text) {
                validateInterpolations(text.text(), text.span(), scope, owner, accumulator);
            } else if (node instanceof ElementNode element) {
                validateElement(element, scope, owner, accumulator);
            }
        }
    }

    private void validateElement(
            ElementNode element,
            TypeScope outerScope,
            String owner,
            Accumulator accumulator) {
        Map<String, AttributeNode> directives = directives(element);
        TypeScope scope = outerScope;
        AttributeNode each = directives.get("comp:each");
        if (each != null) {
            EachSpec spec = each(each);
            TypeResult source = validateExpression(
                    spec.expression(), subspan(each.valueSpan(), each.value(), spec.expressionStart(), spec.expressionEnd()),
                    scope, owner, accumulator);
            TypeRef elementType = source.state() == TypeResult.State.VALID
                    ? types.iterationElement(source.type().orElseThrow())
                            .orElseGet(() -> new TypeRef.Dynamic(DynamicReason.DYNAMIC_INPUT.name()))
                    : new TypeRef.Dynamic(source.dynamicReason().orElse(DynamicReason.DYNAMIC_INPUT).name());
            scope = scope.child(Map.of(spec.item(), elementType, spec.state(), TypeSystem.ITERATION_STATE));
        }

        AttributeNode with = directives.get("comp:with");
        if (with != null) {
            for (Binding binding : bindings(with)) {
                TypeResult value = validateExpression(
                        binding.expression(),
                        subspan(
                                with.valueSpan(),
                                with.value(),
                                binding.expressionStart(),
                                binding.expressionEnd()),
                        scope,
                        owner,
                        accumulator);
                scope = scope.child(Map.of(
                        binding.name(),
                        value.state() == TypeResult.State.VALID
                                ? value.type().orElseThrow()
                                : new TypeRef.Dynamic(
                                        value.dynamicReason().orElse(DynamicReason.DYNAMIC_INPUT).name())));
            }
        }

        for (Map.Entry<String, AttributeNode> directive : directives.entrySet()) {
            String name = directive.getKey();
            if (name.equals("comp:each") || name.equals("comp:with")) {
                continue;
            }
            if (name.equals("comp:case") && directive.getValue().value().trim().equals("*")) {
                continue;
            }
            if (name.equals("comp:if")
                    || name.equals("comp:switch")
                    || name.equals("comp:case")
                    || name.equals("comp:unless")
                    || name.equals("comp:text")
                    || name.equals("comp:utext")
                    || name.equals("comp:raw")
                    || name.startsWith("comp:attr-")
                    || name.startsWith("comp:class-")) {
                validateValue(directive.getValue().value(), directive.getValue().valueSpan(), scope, owner, accumulator);
            }
        }

        Optional<String> componentName = componentName(element);
        if (componentName.isPresent()) {
            ComponentContract target = componentsByName.get(componentName.orElseThrow());
            if (target != null) {
                validateComponentArguments(element, target, scope, owner, accumulator);
            }
        } else {
            for (AttributeNode attribute : element.attributes()) {
                if (!attribute.name().toLowerCase(Locale.ROOT).startsWith("comp:")) {
                    validateInterpolations(
                            attribute.value(), attribute.valueSpan(), scope, owner, accumulator);
                }
            }
        }

        if (!directives.containsKey("comp:raw")
                && !directives.containsKey("comp:text")
                && !directives.containsKey("comp:utext")) {
            validateNodes(element.children(), scope, owner, accumulator);
        }
    }

    private void validateComponentArguments(
            ElementNode element,
            ComponentContract target,
            TypeScope scope,
            String owner,
            Accumulator accumulator) {
        Map<String, ParameterContract> parameters = new LinkedHashMap<>();
        target.parameters().forEach(parameter -> parameters.put(parameter.name(), parameter));
        for (AttributeNode attribute : element.attributes()) {
            if (attribute.name().toLowerCase(Locale.ROOT).startsWith("comp:")) {
                continue;
            }
            ParameterContract parameter = parameters.get(attribute.name());
            if (parameter == null) {
                continue;
            }
            TypeRef expected = types.parse(parameter.typeSignature());
            String source = attribute.value().trim();
            if (isCompleteValue(source)) {
                TypeResult actual = inferValue(attribute.value(), attribute.valueSpan(), scope, owner);
                if (actual.state() == TypeResult.State.VALID
                        && !types.isAssignable(expected, actual.type().orElseThrow())) {
                    accumulator.add(TypeResult.invalid(typeMismatch(
                            attribute,
                            target.name(),
                            parameter.name(),
                            expected,
                            actual.type().orElseThrow())));
                } else {
                    accumulator.add(actual);
                }
            } else {
                Optional<TypeRef> literal = literalType(attribute.value(), expected);
                if (literal.isEmpty() || !types.isAssignable(expected, literal.orElseThrow())) {
                    accumulator.add(TypeResult.invalid(typeMismatch(
                            attribute,
                            target.name(),
                            parameter.name(),
                            expected,
                            literal.orElse(TypeSystem.STRING))));
                } else {
                    accumulator.add(TypeResult.valid(literal.orElseThrow()));
                }
            }
        }
    }

    private TypeResult validateValue(
            String source,
            SourceSpan span,
            TypeScope scope,
            String owner,
            Accumulator accumulator) {
        TypeResult result = inferValue(source, span, scope, owner);
        accumulator.add(result);
        return result;
    }

    private TypeResult inferValue(
            String source,
            SourceSpan span,
            TypeScope scope,
            String owner) {
        String trimmed = source.trim();
        if (trimmed.startsWith("#{") && trimmed.endsWith("}")) {
            MessageExpression message = messages.parse(source, span);
            TypeResult aggregate = TypeResult.valid(TypeSystem.STRING);
            List<ValidationDiagnostic> diagnostics = new ArrayList<>();
            for (MessageExpression.Argument argument : message.arguments()) {
                TypeResult result = inferExpression(argument.source(), argument.span(), scope, owner);
                if (result.state() == TypeResult.State.INVALID) {
                    diagnostics.addAll(result.diagnostics());
                } else if (aggregate.state() != TypeResult.State.INVALID
                        && result.state() == TypeResult.State.DYNAMIC) {
                    aggregate = TypeResult.dynamic(result.dynamicReason().orElseThrow(), TypeSystem.STRING);
                }
            }
            return diagnostics.isEmpty()
                    ? aggregate
                    : TypeResult.invalid(diagnostics, TypeSystem.STRING);
        }
        return inferExpression(source, span, scope, owner);
    }

    private TypeResult validateExpression(
            String source,
            SourceSpan span,
            TypeScope scope,
            String owner,
            Accumulator accumulator) {
        TypeResult result = inferExpression(source, span, scope, owner);
        accumulator.add(result);
        return result;
    }

    private TypeResult inferExpression(
            String source, SourceSpan span, TypeScope scope, String owner) {
        return new ExpressionTypeValidator(types, owner)
                .validate(expressions.parse(source, span), scope);
    }

    private void validateInterpolations(
            String source,
            SourceSpan container,
            TypeScope scope,
            String owner,
            Accumulator accumulator) {
        int cursor = 0;
        while (cursor < source.length()) {
            int start = firstExpression(
                    source.indexOf("${", cursor),
                    source.indexOf("@{", cursor),
                    source.indexOf("#{", cursor));
            if (start < 0) {
                return;
            }
            int end = closingBrace(source, start + 2);
            if (end < 0) {
                return;
            }
            String value = source.substring(start, end + 1);
            validateValue(
                    value,
                    subspan(container, source, start, end + 1),
                    scope,
                    owner,
                    accumulator);
            cursor = end + 1;
        }
    }

    private static ValidationDiagnostic typeMismatch(
            AttributeNode attribute,
            String component,
            String subject,
            TypeRef expected,
            TypeRef actual) {
        return new ValidationDiagnostic(
                DiagnosticCode.TYPE_MISMATCH,
                DiagnosticSeverity.ERROR,
                "component argument '" + subject + "' expects " + expected.signature()
                        + " but received " + actual.signature(),
                attribute.valueSpan(),
                Optional.of(component),
                Optional.of(subject),
                List.of(),
                Optional.empty(),
                Optional.of(expected.signature()),
                Optional.of(actual.signature()));
    }

    private static Optional<TypeRef> literalType(String value, TypeRef expected) {
        String signature = expected.signature();
        try {
            return switch (signature) {
                case "boolean", "java.lang.Boolean" ->
                        value.equals("true") || value.equals("false")
                                ? Optional.of(TypeSystem.BOOLEAN)
                                : Optional.empty();
                case "byte", "java.lang.Byte" -> { Byte.parseByte(value); yield Optional.of(expected); }
                case "short", "java.lang.Short" -> { Short.parseShort(value); yield Optional.of(expected); }
                case "int", "java.lang.Integer" -> { Integer.parseInt(value); yield Optional.of(expected); }
                case "long", "java.lang.Long" -> { Long.parseLong(value); yield Optional.of(expected); }
                case "float", "java.lang.Float" -> { Float.parseFloat(value); yield Optional.of(expected); }
                case "double", "java.lang.Double" -> { Double.parseDouble(value); yield Optional.of(expected); }
                case "java.math.BigInteger" -> { new BigInteger(value); yield Optional.of(expected); }
                case "java.math.BigDecimal" -> { new BigDecimal(value); yield Optional.of(expected); }
                case "char", "java.lang.Character" ->
                        value.length() == 1
                                ? Optional.of(new TypeRef.Primitive("char"))
                                : Optional.empty();
                default -> Optional.of(TypeSystem.STRING);
            };
        } catch (NumberFormatException ignored) {
            return Optional.empty();
        }
    }

    private static Map<String, AttributeNode> directives(ElementNode element) {
        Map<String, AttributeNode> result = new LinkedHashMap<>();
        for (AttributeNode attribute : element.attributes()) {
            String name = attribute.name().toLowerCase(Locale.ROOT);
            if (name.startsWith("comp:")) {
                result.put(name, attribute);
            }
        }
        return result;
    }

    private static Optional<String> componentName(ElementNode element) {
        String name = element.name();
        if (!name.regionMatches(true, 0, "comp:", 0, 5)
                || name.equalsIgnoreCase("comp:slot")
                || name.equalsIgnoreCase("comp:block")
                || name.equalsIgnoreCase("comp:fill")) {
            return Optional.empty();
        }
        return Optional.of(name.substring(5));
    }

    private static EachSpec each(AttributeNode attribute) {
        int separator = attribute.value().indexOf(':');
        if (separator < 0) {
            throw new IllegalArgumentException("comp:each must use 'item : expression'");
        }
        String[] names = attribute.value().substring(0, separator).trim().split(",", 2);
        String item = names[0].trim();
        String state = names.length == 2 ? names[1].trim() : item + "State";
        int start = separator + 1;
        while (start < attribute.value().length()
                && Character.isWhitespace(attribute.value().charAt(start))) {
            start++;
        }
        int end = attribute.value().length();
        while (end > start && Character.isWhitespace(attribute.value().charAt(end - 1))) {
            end--;
        }
        return new EachSpec(item, state, attribute.value().substring(start, end), start, end);
    }

    private static List<Binding> bindings(AttributeNode attribute) {
        List<Binding> result = new ArrayList<>();
        for (int[] range : dev.harmonia.core.parser.WithBindingSplitter.ranges(attribute.value())) {
            int start = range[0];
            int cursor = range[1];
            String binding = attribute.value().substring(start, cursor);
            int equals = binding.indexOf('=');
            if (equals < 0) {
                throw new IllegalArgumentException("comp:with bindings require name=expression");
            }
            String name = binding.substring(0, equals).trim();
            int expressionStart = start + equals + 1;
            while (expressionStart < cursor
                    && Character.isWhitespace(attribute.value().charAt(expressionStart))) {
                expressionStart++;
            }
            int expressionEnd = cursor;
            while (expressionEnd > expressionStart
                    && Character.isWhitespace(attribute.value().charAt(expressionEnd - 1))) {
                expressionEnd--;
            }
            result.add(new Binding(
                    name,
                    attribute.value().substring(expressionStart, expressionEnd),
                    expressionStart,
                    expressionEnd));
        }
        return List.copyOf(result);
    }

    private static SourceSpan subspan(
            SourceSpan container, String source, int relativeStart, int relativeEnd) {
        int startLine = container.startLine();
        int startColumn = container.startColumn();
        for (int index = 0; index < relativeStart; index++) {
            if (source.charAt(index) == '\n') {
                startLine++;
                startColumn = 1;
            } else {
                startColumn++;
            }
        }
        int endLine = startLine;
        int endColumn = startColumn;
        for (int index = relativeStart; index < relativeEnd; index++) {
            if (source.charAt(index) == '\n') {
                endLine++;
                endColumn = 1;
            } else {
                endColumn++;
            }
        }
        return new SourceSpan(
                container.resourcePath(),
                container.startOffset() + relativeStart,
                container.startOffset() + relativeEnd,
                startLine,
                startColumn,
                endLine,
                endColumn);
    }

    private static int firstExpression(int... candidates) {
        int first = -1;
        for (int candidate : candidates) {
            if (candidate >= 0 && (first < 0 || candidate < first)) {
                first = candidate;
            }
        }
        return first;
    }

    private static int closingBrace(String source, int start) {
        boolean quoted = false;
        boolean escaped = false;
        char quote = 0;
        int nested = 0;
        for (int index = start; index < source.length(); index++) {
            char character = source.charAt(index);
            if (quoted) {
                if (escaped) {
                    escaped = false;
                } else if (character == '\\') {
                    escaped = true;
                } else if (character == quote) {
                    quoted = false;
                }
            } else if (character == '\'' || character == '"') {
                quoted = true;
                quote = character;
            } else if ((character == '$' || character == '@' || character == '#')
                    && index + 1 < source.length()
                    && source.charAt(index + 1) == '{') {
                nested++;
                index++;
            } else if (character == '}') {
                if (nested == 0) {
                    return index;
                }
                nested--;
            }
        }
        return -1;
    }

    private static boolean isCompleteValue(String value) {
        return dev.harmonia.core.render.Interpolator.isSingleExpression(value);
    }

    private static final class Accumulator {
        private final List<ValidationDiagnostic> diagnostics = new ArrayList<>();
        private ValidationCoverage coverage = ValidationCoverage.empty();

        private void add(TypeResult result) {
            diagnostics.addAll(result.diagnostics());
            coverage = coverage.plus(result);
        }
    }

    private record ScopeOwner(TypeScope scope, String name) {
    }

    private record EachSpec(
            String item,
            String state,
            String expression,
            int expressionStart,
            int expressionEnd) {
    }

    private record Binding(
            String name,
            String expression,
            int expressionStart,
            int expressionEnd) {
    }
}
