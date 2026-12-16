package dev.harmonia.core.ast.normalize;

import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Validates the structural component subset while retaining the shared template AST.
 * Parameter and fill source order remains the order in the original node.
 */
public final class ComponentNormalizer {
    private static final Set<String> BLOCK_DIRECTIVES =
            Set.of("comp:each", "comp:with", "comp:if", "comp:unless", "comp:switch", "comp:case");

    public Template normalize(Template template) {
        return new Template(template.resource(), normalizeNodes(template.nodes()));
    }

    private List<TemplateNode> normalizeNodes(List<TemplateNode> nodes) {
        List<TemplateNode> result = new ArrayList<>(nodes.size());
        for (TemplateNode node : nodes) {
            if (node instanceof ElementNode element) {
                validate(element);
                result.add(new ElementNode(
                        element.name(), element.attributes(), normalizeNodes(element.children()), element.voidElement(), element.span()));
            } else {
                result.add(node);
            }
        }
        return List.copyOf(result);
    }

    private static void validate(ElementNode element) {
        String name = element.name().toLowerCase(Locale.ROOT);
        if (!name.startsWith("comp:")) return;
        if (name.equals("comp:fill")) {
            requireAttribute(element, "slot");
        } else if (name.equals("comp:block")) {
            for (AttributeNode attribute : element.attributes()) {
                String attributeName = attribute.name().toLowerCase(Locale.ROOT);
                if (!BLOCK_DIRECTIVES.contains(attributeName)) {
                    throw invalid(element, "comp:block only accepts comp:each, comp:with, comp:if, comp:unless,"
                            + " comp:switch and comp:case, not " + attribute.name());
                }
            }
        } else if (name.equals("comp:slot")) {
            requireAttribute(element, "name");
        } else {
            Set<String> parameters = new LinkedHashSet<>();
            Set<String> fills = new LinkedHashSet<>();
            for (AttributeNode attribute : element.attributes()) {
                if (!attribute.name().toLowerCase(Locale.ROOT).startsWith("comp:")) {
                    if (!parameters.add(attribute.name())) {
                        throw invalid(element, "duplicate component parameter " + attribute.name());
                    }
                }
            }
            for (TemplateNode child : element.children()) {
                if (child instanceof ElementNode fill && fill.name().equalsIgnoreCase("comp:fill")) {
                    String slot = attribute(fill, "slot");
                    if (!fills.add(slot)) throw invalid(fill, "duplicate component fill " + slot);
                }
            }
        }
    }

    private static void requireAttribute(ElementNode element, String name) {
        if (attribute(element, name).isBlank()) throw invalid(element, "missing " + name + " attribute");
    }

    private static String attribute(ElementNode element, String name) {
        return element.attributes().stream()
                .filter(attribute -> attribute.name().equalsIgnoreCase(name))
                .findFirst()
                .map(AttributeNode::value)
                .orElse("");
    }

    private static IllegalArgumentException invalid(ElementNode node, String message) {
        return new IllegalArgumentException(node.span().resourcePath() + ":" + node.span().startLine() + ": " + message);
    }
}
