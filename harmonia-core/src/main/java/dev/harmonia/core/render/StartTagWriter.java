package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.render.PreparedPrograms.PreparedAttribute;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.program.RenderInstruction;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Writes element start tags, resolving dynamic attributes and merged classes. */
final class StartTagWriter {
    private final ValueResolver resolver;
    private final Interpolator interpolator;

    StartTagWriter(ValueResolver resolver, Interpolator interpolator) {
        this.resolver = resolver;
        this.interpolator = interpolator;
    }

    void writeStart(
            ElementNode element,
            PreparedElement prepared,
            RenderFrame frame,
            RenderContext context,
            Appendable output) throws IOException {
        if (prepared != null && prepared.simpleAttributes()) {
            writeSimpleStart(element, prepared, frame, context, output);
            return;
        }
        Map<String, RenderedAttribute> attributes = null;
        Set<String> classes = null;
        List<AttributeNode> sourceAttributes = element.attributes();
        for (int index = 0; index < sourceAttributes.size(); index++) {
            AttributeNode attribute = sourceAttributes.get(index);
            PreparedAttribute preparedAttribute = prepared == null ? null : prepared.attributes().get(index);
            String name = preparedAttribute == null
                    ? attribute.name().toLowerCase(Locale.ROOT)
                    : preparedAttribute.name();
            if (name.startsWith("comp:")) {
                if (name.startsWith("comp:attr-")) {
                    String target = attribute.name().substring("comp:attr-".length());
                    Object dynamic = resolver.value(attribute, frame, context);
                    if (attributes == null) {
                        attributes = new LinkedHashMap<>();
                    }
                    if (dynamic == null || Boolean.FALSE.equals(dynamic)) {
                        attributes.remove(preparedAttribute == null
                                ? target.toLowerCase(Locale.ROOT)
                                : preparedAttribute.dynamicTarget());
                    } else {
                        String rendered = ExpressionEvaluator.string(dynamic);
                        if (attribute.value().trim().startsWith("@{")) {
                            rendered = Escapers.url(rendered);
                        }
                        attributes.put(preparedAttribute == null
                                ? target.toLowerCase(Locale.ROOT)
                                : preparedAttribute.dynamicTarget(), new RenderedAttribute(target, rendered, '"'));
                    }
                } else if (name.startsWith("comp:class-")
                        && ExpressionEvaluator.truthy(resolver.value(attribute, frame, context))) {
                    if (classes == null) {
                        classes = new LinkedHashSet<>();
                    }
                    classes.add(attribute.name().substring("comp:class-".length()));
                }
                continue;
            }
            String rendered = interpolator.interpolate(
                    attribute.value(), attribute.span(), frame, context, true, false,
                    prepared == null ? null : prepared.attributes().get(index).interpolation());
            if (attributes == null) {
                attributes = new LinkedHashMap<>();
            }
            attributes.put(name, new RenderedAttribute(attribute.name(), rendered, attribute.quote()));
            if (name.equals("class") && !rendered.isBlank()) {
                if (classes == null) {
                    classes = new LinkedHashSet<>();
                }
                addClassTokens(rendered, classes);
            }
        }
        if (classes != null && !classes.isEmpty()) {
            if (attributes == null) {
                attributes = new LinkedHashMap<>();
            }
            attributes.put("class", new RenderedAttribute("class", String.join(" ", classes), '"'));
        }
        output.append("<").append(element.name());
        if (attributes != null) {
            for (RenderedAttribute attribute : attributes.values()) {
                output.append(" ").append(attribute.name);
                if (attribute.quote != 0) {
                    output.append("=\"").append(Escapers.attribute(attribute.value, '"')).append("\"");
                }
            }
        }
        output.append(">");
    }

    private static void addClassTokens(String value, Set<String> classes) {
        int length = value.length();
        int start = -1;
        for (int i = 0; i < length; i++) {
            char c = value.charAt(i);
            boolean space = c == ' ' || c == '\t' || c == '\n' || c == '\u000B' || c == '\f' || c == '\r';
            if (!space && start < 0) {
                start = i;
            } else if (space && start >= 0) {
                classes.add(value.substring(start, i));
                start = -1;
            }
        }
        if (start >= 0) {
            classes.add(value.substring(start));
        }
    }

    private void writeSimpleStart(
            ElementNode element, PreparedElement prepared, RenderFrame frame,
            RenderContext context, Appendable output) throws IOException {
        output.append("<").append(element.name());
        List<AttributeNode> sourceAttributes = element.attributes();
        for (int index = 0; index < sourceAttributes.size(); index++) {
            AttributeNode attribute = sourceAttributes.get(index);
            PreparedAttribute metadata = prepared.attributes().get(index);
            if (metadata.name().startsWith("comp:attr-")) {
                Object dynamic = resolver.value(attribute, frame, context);
                if (dynamic == null || Boolean.FALSE.equals(dynamic)) {
                    continue;
                }
                String rendered = ExpressionEvaluator.string(dynamic);
                if (attribute.value().trim().startsWith("@{")) {
                    rendered = Escapers.url(rendered);
                }
                output.append(" ").append(metadata.dynamicName())
                        .append("=\"").append(Escapers.attribute(rendered, '"')).append("\"");
            } else if (!metadata.name().startsWith("comp:")) {
                String rendered = interpolator.interpolate(
                        attribute.value(), attribute.span(), frame, context, true, false,
                        prepared.attributes().get(index).interpolation());
                output.append(" ").append(attribute.name());
                if (attribute.quote() != 0) {
                    output.append("=\"").append(Escapers.attribute(rendered, '"')).append("\"");
                }
            }
        }
        output.append(">");
    }

    void writeLiteral(List<RenderInstruction> instructions, Appendable output) throws IOException {
        for (RenderInstruction instruction : instructions) {
            if (instruction instanceof RenderInstruction.Literal text) {
                output.append(text.text());
            } else if (instruction instanceof RenderInstruction.Comment comment) {
                output.append(comment.text());
            } else if (instruction instanceof RenderInstruction.Doctype doctype) {
                output.append(doctype.text());
            } else {
                ElementNode element = ((RenderInstruction.Element) instruction).target();
                output.append("<").append(element.name());
                for (AttributeNode attribute : element.attributes()) {
                    output.append(" ").append(attribute.name());
                    if (attribute.quote() != 0) {
                        output.append("=").append(String.valueOf(attribute.quote()))
                                .append(attribute.value()).append(String.valueOf(attribute.quote()));
                    }
                }
                output.append(">");
                if (!element.voidElement()) {
                    writeLiteral(((RenderInstruction.Element) instruction).children(), output);
                    output.append("</").append(element.name()).append(">");
                }
            }
        }
    }

    private record RenderedAttribute(String name, String value, char quote) {
    }
}
