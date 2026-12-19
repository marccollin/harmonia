package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderingException;
import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.parser.message.MessageExpression;
import dev.harmonia.core.parser.message.MessageExpressionParser;
import dev.harmonia.core.render.PreparedPrograms.EachSpec;
import dev.harmonia.core.render.PreparedPrograms.ElementKind;
import dev.harmonia.core.render.PreparedPrograms.PreparedDirective;
import dev.harmonia.core.render.PreparedPrograms.Interpolation;
import dev.harmonia.core.render.PreparedPrograms.InterpolationPart;
import dev.harmonia.core.render.PreparedPrograms.InterpolationText;
import dev.harmonia.core.render.PreparedPrograms.InterpolationValue;
import dev.harmonia.core.render.PreparedPrograms.PreparedAttribute;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.PreparedPrograms.PreparedMessage;
import dev.harmonia.core.render.PreparedPrograms.PreparedMessageArgument;
import dev.harmonia.core.render.PreparedPrograms.PreparedValue;
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Precomputes directives, interpolations and parsed expressions for render programs. */
final class RenderPreparation {
    private final ExpressionParser expressions;
    private final MessageExpressionParser messages = new MessageExpressionParser();

    RenderPreparation(ExpressionParser expressions) {
        this.expressions = expressions;
    }

    PreparedPrograms prepare(Iterable<RenderProgram> programs) {
        IdentityHashMap<ElementNode, PreparedElement> prepared = new IdentityHashMap<>();
        IdentityHashMap<Object, Interpolation> interpolations = new IdentityHashMap<>();
        IdentityHashMap<AttributeNode, PreparedAttribute> attributes = new IdentityHashMap<>();
        for (RenderProgram program : programs) {
            prepareDirectives(program.instructions(), prepared, interpolations, attributes);
        }
        return new PreparedPrograms(
                Collections.unmodifiableMap(prepared),
                Collections.unmodifiableMap(interpolations),
                Collections.unmodifiableMap(attributes));
    }

    static Map<String, AttributeNode> directives(ElementNode element) {
        Map<String, AttributeNode> directives = new LinkedHashMap<>();
        for (AttributeNode attribute : element.attributes()) {
            String name = attribute.name().toLowerCase(Locale.ROOT);
            if (name.startsWith("comp:")) {
                directives.put(name, attribute);
            }
        }
        return directives;
    }

    /** Builds the metadata for an element that was not prepared ahead of time; values are parsed lazily. */
    static PreparedElement unprepared(ElementNode element) {
        Map<String, AttributeNode> directives = directives(element);
        Map<String, PreparedDirective> values = new LinkedHashMap<>();
        directives.forEach((name, attribute) -> values.put(name, new PreparedDirective(attribute, null)));
        return preparedElement(element, directives, values, List.of(), null, false);
    }

    private static PreparedElement preparedElement(
            ElementNode element, Map<String, AttributeNode> directives, Map<String, PreparedDirective> values,
            List<PreparedAttribute> attributes, EachSpec each, boolean simpleAttributes) {
        String name = element.name();
        ElementKind kind = name.equalsIgnoreCase("comp:slot")
                ? ElementKind.SLOT
                : name.equalsIgnoreCase("comp:block")
                        ? ElementKind.BLOCK
                        : name.startsWith("comp:") && !name.equalsIgnoreCase("comp:fill")
                                ? ElementKind.CALL
                                : ElementKind.PLAIN;
        return new PreparedElement(
                directives, attributes, each, simpleAttributes, kind, values.get("comp:each"), values.get("comp:with"),
                values.get("comp:if"), values.get("comp:unless"), values.get("comp:raw"), values.get("comp:text"),
                values.get("comp:utext"), values.get("comp:switch"), values.get("comp:case"),
                kind == ElementKind.CALL ? new PreparedPrograms.CallSite() : null);
    }

    private void prepareDirectives(
            List<RenderInstruction> instructions,
            IdentityHashMap<ElementNode, PreparedElement> prepared,
            IdentityHashMap<Object, Interpolation> interpolations,
            IdentityHashMap<AttributeNode, PreparedAttribute> preparedAttributes) {
        for (RenderInstruction instruction : instructions) {
            if (instruction instanceof RenderInstruction.Literal literal) {
                if (Interpolator.hasExpression(literal.text())) {
                    interpolations.put(literal, compileInterpolation(literal.text(), literal.span()));
                }
            } else if (instruction instanceof RenderInstruction.Element compiledElement) {
                ElementNode element = compiledElement.target();
                Map<String, AttributeNode> directives = new LinkedHashMap<>();
                Map<String, PreparedDirective> directiveValues = new LinkedHashMap<>();
                List<PreparedAttribute> attributes = new ArrayList<>(element.attributes().size());
                Set<String> renderedNames = new LinkedHashSet<>();
                boolean simpleAttributes = true;
                EachSpec each = null;
                for (AttributeNode attribute : element.attributes()) {
                    String name = attribute.name().toLowerCase(Locale.ROOT);
                    String dynamicTarget = name.startsWith("comp:attr-")
                            ? attribute.name().substring("comp:attr-".length()).toLowerCase(Locale.ROOT)
                            : null;
                    String dynamicName = name.startsWith("comp:attr-")
                            ? attribute.name().substring("comp:attr-".length())
                            : null;
                    Interpolation interpolation = Interpolator.hasExpression(attribute.value())
                            ? compileInterpolation(attribute.value(), attribute.valueSpan())
                            : null;
                    PreparedValue value = Interpolator.isSingleExpression(attribute.value())
                            ? compileValue(attribute.value(), attribute.valueSpan())
                            : null;
                    PreparedAttribute preparedAttribute = new PreparedAttribute(
                            name, dynamicTarget, dynamicName, interpolation, value);
                    attributes.add(preparedAttribute);
                    preparedAttributes.put(attribute, preparedAttribute);
                    if (interpolation != null) {
                        interpolations.put(attribute, interpolation);
                    }
                    if (dynamicTarget != null) {
                        if (dynamicTarget.equals("class") || !renderedNames.add(dynamicTarget)) {
                            simpleAttributes = false;
                        }
                    } else if (name.startsWith("comp:class-") || name.equals("class")) {
                        simpleAttributes = false;
                    } else if (!name.startsWith("comp:") && !renderedNames.add(name)) {
                        simpleAttributes = false;
                    }
                    if (name.startsWith("comp:")) {
                        directives.put(name, attribute);
                        directiveValues.put(name, new PreparedDirective(attribute, value));
                        if (name.equals("comp:each")) {
                            each = each(attribute, true);
                        }
                    }
                }
                prepared.put(element, preparedElement(
                        element, Map.copyOf(directives), directiveValues, List.copyOf(attributes), each,
                        simpleAttributes));
                if (!directives.containsKey("comp:raw")) {
                    prepareDirectives(compiledElement.children(), prepared, interpolations, preparedAttributes);
                }
            }
        }
    }

    private Interpolation compileInterpolation(String source, SourceSpan span) {
        List<InterpolationPart> parts = new ArrayList<>();
        int cursor = 0;
        int capacity = 0;
        while (cursor < source.length()) {
            int start = Interpolator.firstExpression(
                    source.indexOf("${", cursor),
                    source.indexOf("@{", cursor),
                    source.indexOf("#{", cursor));
            if (start < 0) {
                String text = source.substring(cursor);
                parts.add(new InterpolationText(text));
                capacity += text.length();
                break;
            }
            if (start > cursor) {
                String text = source.substring(cursor, start);
                parts.add(new InterpolationText(text));
                capacity += text.length();
            }
            int end = Interpolator.closingBrace(source, start + 2);
            if (end < 0) {
                throw new RenderingException(span.resourcePath() + ":" + span.startLine() + ":"
                        + span.startColumn() + ": Unterminated expression");
            }
            String expressionSource = source.substring(start, end + 1);
            parts.add(new InterpolationValue(compileValue(expressionSource, span), source.charAt(start) == '@'));
            cursor = end + 1;
        }
        return new Interpolation(List.copyOf(parts), capacity);
    }

    private PreparedValue compileValue(String source, SourceSpan span) {
        if (source.trim().startsWith("#{")) {
            MessageExpression parsed = messages.parse(source, span);
            List<PreparedMessageArgument> arguments = new ArrayList<>(parsed.arguments().size());
            for (MessageExpression.Argument argument : parsed.arguments()) {
                arguments.add(new PreparedMessageArgument(
                        argument.source(), argument.span(), expressions.parse(argument.source(), argument.span())));
            }
            return new PreparedValue(source, span, null, new PreparedMessage(parsed.key(), List.copyOf(arguments)));
        }
        return new PreparedValue(source, span, expressions.parse(source, span), null);
    }

    /** The bindings of a {@code comp:with}; an expression is null when its source is a message. */
    WithSpec with(AttributeNode attribute) {
        ValueResolver.WithBindings parsed = ValueResolver.parseBindings(attribute.value());
        Expression[] parsedExpressions = new Expression[parsed.names().length];
        for (int index = 0; index < parsedExpressions.length; index++) {
            String source = parsed.expressions()[index];
            parsedExpressions[index] = source.startsWith("#{") ? null : expressions.parse(source, attribute.span());
        }
        String[] names = parsed.names().clone();
        for (int index = 0; index < names.length; index++) {
            names[index] = names[index].intern();
        }
        return new WithSpec(names, parsed.expressions(), parsedExpressions);
    }

    record WithSpec(String[] names, String[] sources, Expression[] expressions) {
    }

    EachSpec each(AttributeNode attribute, boolean prepareExpression) {
        String[] split = attribute.value().split(":", 2);
        if (split.length != 2) {
            throw new RenderingException(attribute.span().resourcePath() + ":" + attribute.span().startLine()
                    + ":" + attribute.span().startColumn() + ": comp:each must use 'item : expression'");
        }
        String[] names = split[0].trim().split(",", 2);
        String item = names[0].trim();
        if (!item.matches("[A-Za-z_][A-Za-z0-9_]*")) {
            throw new RenderingException("Invalid comp:each variable");
        }
        String source = split[1].trim();
        // Names are interned: frame lookups compare them by identity first.
        return new EachSpec(
                item.intern(),
                (names.length == 2 ? names[1].trim() : item + "State").intern(),
                source,
                prepareExpression ? expressions.parse(source, attribute.span()) : null);
    }
}
