package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.render.PreparedPrograms.PreparedAttribute;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.program.RenderInstruction;
import java.io.IOException;
import java.util.List;
import java.util.Locale;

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
        AttributeList attributes = null;
        TokenList classes = null;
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
                        attributes = new AttributeList();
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
                        classes = new TokenList();
                    }
                    classes.add(attribute.name().substring("comp:class-".length()));
                }
                continue;
            }
            String rendered = interpolator.interpolate(
                    attribute.value(), attribute.span(), frame, context, true, false,
                    prepared == null ? null : prepared.attributes().get(index).interpolation());
            if (attributes == null) {
                attributes = new AttributeList();
            }
            attributes.put(name, new RenderedAttribute(attribute.name(), rendered, attribute.quote()));
            if (name.equals("class") && !rendered.isBlank()) {
                if (classes == null) {
                    classes = new TokenList();
                }
                addClassTokens(rendered, classes);
            }
        }
        if (classes != null && !classes.isEmpty()) {
            if (attributes == null) {
                attributes = new AttributeList();
            }
            attributes.put("class", new RenderedAttribute("class", classes.join(), '"'));
        }
        output.append("<").append(element.name());
        if (attributes != null) {
            for (int i = 0; i < attributes.size; i++) {
                RenderedAttribute attribute = attributes.values[i];
                output.append(" ").append(attribute.name);
                if (attribute.quote != 0) {
                    output.append("=\"");
                    Escapers.appendAttribute(output, attribute.value, '"');
                    output.append("\"");
                }
            }
        }
        output.append(">");
    }

    private static void addClassTokens(String value, TokenList classes) {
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
                output.append(" ").append(metadata.dynamicName()).append("=\"");
                Escapers.appendAttribute(output, rendered, '"');
                output.append("\"");
            } else if (!metadata.name().startsWith("comp:")) {
                String rendered = interpolator.interpolate(
                        attribute.value(), attribute.span(), frame, context, true, false,
                        prepared.attributes().get(index).interpolation());
                output.append(" ").append(attribute.name());
                if (attribute.quote() != 0) {
                    output.append("=\"");
                    Escapers.appendAttribute(output, rendered, '"');
                    output.append("\"");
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

    /** Insertion-ordered attributes keyed by lowercase name; a repeated key keeps its first position. */
    private static final class AttributeList {
        private String[] keys = new String[6];
        private RenderedAttribute[] values = new RenderedAttribute[6];
        private int size;

        void put(String key, RenderedAttribute value) {
            for (int i = 0; i < size; i++) {
                if (keys[i].equals(key)) {
                    values[i] = value;
                    return;
                }
            }
            if (size == keys.length) {
                keys = java.util.Arrays.copyOf(keys, size * 2);
                values = java.util.Arrays.copyOf(values, size * 2);
            }
            keys[size] = key;
            values[size++] = value;
        }

        void remove(String key) {
            for (int i = 0; i < size; i++) {
                if (keys[i].equals(key)) {
                    System.arraycopy(keys, i + 1, keys, i, size - i - 1);
                    System.arraycopy(values, i + 1, values, i, size - i - 1);
                    size--;
                    keys[size] = null;
                    values[size] = null;
                    return;
                }
            }
        }
    }

    /** Insertion-ordered distinct class tokens. */
    private static final class TokenList {
        private String[] tokens = new String[4];
        private int size;

        void add(String token) {
            for (int i = 0; i < size; i++) {
                if (tokens[i].equals(token)) {
                    return;
                }
            }
            if (size == tokens.length) {
                tokens = java.util.Arrays.copyOf(tokens, size * 2);
            }
            tokens[size++] = token;
        }

        boolean isEmpty() {
            return size == 0;
        }

        String join() {
            return size == 1 ? tokens[0] : String.join(" ", java.util.Arrays.copyOf(tokens, size));
        }
    }
}
