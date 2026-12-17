package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderDiagnostic;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.parser.message.MessageExpression;
import dev.harmonia.core.parser.message.MessageExpressionParser;
import dev.harmonia.core.render.PreparedPrograms.PreparedAttribute;
import dev.harmonia.core.render.PreparedPrograms.PreparedMessageArgument;
import dev.harmonia.core.render.PreparedPrograms.PreparedValue;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/** Evaluates template values, messages and bindings, applying the unresolved-value policy. */
final class ValueResolver {
    private final ExpressionEvaluator evaluator;
    private final ExpressionParser expressions;
    private final MessageExpressionParser messages = new MessageExpressionParser();
    private volatile PreparedPrograms prepared = PreparedPrograms.EMPTY;

    ValueResolver(ExpressionEvaluator evaluator, ExpressionParser expressions) {
        this.evaluator = evaluator;
        this.expressions = expressions;
    }

    ExpressionEvaluator evaluator() {
        return evaluator;
    }

    PreparedPrograms prepared() {
        return prepared;
    }

    void publish(PreparedPrograms prepared) {
        this.prepared = prepared;
    }

    Object value(
            String source, SourceSpan span, RenderFrame frame, RenderContext context) {
        if (source.trim().startsWith("#{")) {
            return message(source, span, frame, context);
        }
        Expression expression = expressions.parse(source, span);
        return value(expression, source, span, frame, context);
    }

    Object value(AttributeNode attribute, RenderFrame frame, RenderContext context) {
        PreparedAttribute prepared = this.prepared.attributes().get(attribute);
        return prepared == null || prepared.value() == null
                ? value(attribute.value(), attribute.span(), frame, context)
                : value(prepared.value(), frame, context);
    }

    Object value(PreparedValue prepared, RenderFrame frame, RenderContext context) {
        if (prepared.message() != null) {
            List<Object> arguments = new ArrayList<>(prepared.message().arguments().size());
            for (PreparedMessageArgument argument : prepared.message().arguments()) {
                Object evaluated = evaluator.evaluateValueForRendering(argument.expression(), frame);
                if (evaluator.isUnresolvedValue(evaluated)) {
                    return unresolved(argument.source(), argument.span(), context);
                }
                arguments.add(evaluated);
            }
            return context.messageResolver()
                    .resolve(prepared.message().key(), arguments, context.locale())
                    .orElseGet(() -> unresolved(prepared.source(), prepared.span(), context));
        }
        return value(prepared.expression(), prepared.source(), prepared.span(), frame, context);
    }

    Object value(
            Expression expression, String source, SourceSpan span,
            RenderFrame frame, RenderContext context) {
        Object evaluated = evaluator.evaluateValueForRendering(expression, frame);
        if (!evaluator.isUnresolvedValue(evaluated)) {
            return evaluated;
        }
        return unresolved(source, span, context);
    }

    private Object message(
            String source, SourceSpan span, RenderFrame frame, RenderContext context) {
        MessageExpression message = messages.parse(source, span);
        List<Object> arguments = new ArrayList<>();
        for (MessageExpression.Argument argument : message.arguments()) {
            Expression expression = expressions.parse(argument.source(), argument.span());
            Object evaluated = evaluator.evaluateValueForRendering(expression, frame);
            if (evaluator.isUnresolvedValue(evaluated)) {
                return unresolved(argument.source(), argument.span(), context);
            }
            arguments.add(evaluated);
        }
        return context.messageResolver()
                .resolve(message.key(), arguments, context.locale())
                .orElseGet(() -> unresolved(source, span, context));
    }

    private String unresolved(
            String source, SourceSpan span, RenderContext context) {
        String original = Interpolator.isDelimited(source) ? source : "${" + source + "}";
        return switch (context.unresolvedValuePolicy()) {
            case THROW -> throw new RenderingException(
                    span.resourcePath() + ":" + span.startLine() + ":" + span.startColumn() + ": unresolved value");
            case EMPTY -> "";
            case LOG -> {
                context.diagnosticSink().report(new RenderDiagnostic(
                        "UNRESOLVED_VALUE", "Unresolved expression", span.resourcePath(), span.startLine(), span.startColumn()));
                yield "";
            }
            case ORIGINAL -> original;
        };
    }

    record WithBindings(String[] names, String[] expressions) {}

    private static boolean hasDuplicates(String[] names) {
        for (int index = 1; index < names.length; index++) {
            for (int other = 0; other < index; other++) {
                if (names[index].equals(names[other])) return true;
            }
        }
        return false;
    }

    private static final Map<String, WithBindings> WITH_CACHE = new java.util.concurrent.ConcurrentHashMap<>();

    static WithBindings parseBindings(String text) {
        List<int[]> ranges = dev.harmonia.core.parser.WithBindingSplitter.ranges(text);
        String[] names = new String[ranges.size()];
        String[] expressions = new String[ranges.size()];
        for (int index = 0; index < names.length; index++) {
            String[] split = text.substring(ranges.get(index)[0], ranges.get(index)[1]).split("=", 2);
            if (split.length != 2 || !isIdentifier(split[0].trim())) {
                throw new RenderingException("Invalid comp:with binding");
            }
            names[index] = split[0].trim();
            expressions[index] = split[1].trim();
        }
        return new WithBindings(names, expressions);
    }

    private static boolean isIdentifier(String name) {
        if (name.isEmpty() || !(Character.isLetter(name.charAt(0)) && name.charAt(0) < 128 || name.charAt(0) == '_')) {
            return false;
        }
        for (int index = 1; index < name.length(); index++) {
            char c = name.charAt(index);
            if (!(c < 128 && Character.isLetterOrDigit(c)) && c != '_') return false;
        }
        return true;
    }

    Map<String, Object> bindings(AttributeNode attribute, RenderFrame frame, RenderContext context) {
        String text = attribute.value();
        WithBindings parsed = WITH_CACHE.get(text);
        if (parsed == null) {
            parsed = parseBindings(text);
            WITH_CACHE.put(text, parsed);
        }
        int size = parsed.names().length;
        Object[] values = new Object[size];
        for (int index = 0; index < size; index++) {
            values[index] = value(parsed.expressions()[index], attribute.span(), frame, context);
        }
        return bind(parsed.names(), values);
    }

    /** Pairs binding names with their values; with a repeated name the last one wins. */
    static Map<String, Object> bind(String[] names, Object[] values) {
        int size = names.length;
        if (hasDuplicates(names)) {
            Map<String, Object> merged = new LinkedHashMap<>();
            for (int index = 0; index < size; index++) {
                merged.put(names[index], values[index]);
            }
            return merged;
        }
        return new PackedMap<>(names, values, size);
    }
}
