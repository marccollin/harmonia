package dev.harmonia.core.render;

import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.source.SourceSpan;
import java.util.List;
import java.util.Map;

/** Immutable, precomputed render metadata published atomically after {@code prepare}. */
record PreparedPrograms(
        Map<ElementNode, PreparedElement> elements,
        Map<Object, Interpolation> interpolations,
        Map<AttributeNode, PreparedAttribute> attributes) {
    static final PreparedPrograms EMPTY = new PreparedPrograms(Map.of(), Map.of(), Map.of());

    record EachSpec(String item, String state, String source, Expression expression) {
    }

    record PreparedAttribute(
            String name, String dynamicTarget, String dynamicName,
            Interpolation interpolation, PreparedValue value) {
    }

    record PreparedElement(
            Map<String, AttributeNode> directives, List<PreparedAttribute> attributes, EachSpec each,
            boolean simpleAttributes) {
    }

    record PreparedValue(
            String source, SourceSpan span, Expression expression, PreparedMessage message) {
    }

    record PreparedMessage(String key, List<PreparedMessageArgument> arguments) {
    }

    record PreparedMessageArgument(String source, SourceSpan span, Expression expression) {
    }

    sealed interface InterpolationPart permits InterpolationText, InterpolationValue {
    }

    record InterpolationText(String text) implements InterpolationPart {
    }

    record InterpolationValue(PreparedValue value, boolean url) implements InterpolationPart {
    }

    record Interpolation(List<InterpolationPart> parts, int capacity) {
    }
}
