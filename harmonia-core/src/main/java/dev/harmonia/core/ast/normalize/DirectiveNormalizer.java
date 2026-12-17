package dev.harmonia.core.ast.normalize;

import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.parser.html.TemplateParseException;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/** Validates and canonicalizes directive syntax before template validation or compilation. */
public final class DirectiveNormalizer {
    public Template normalize(Template template) {
        for (TemplateNode node : template.nodes()) {
            verify(node, null);
        }
        return template;
    }

    private static void verify(TemplateNode node, ElementNode parent) {
        if (!(node instanceof ElementNode element)) {
            return;
        }
        Set<String> directives = new HashSet<>();
        for (AttributeNode attribute : element.attributes()) {
            String name = attribute.name().toLowerCase(Locale.ROOT);
            if (name.startsWith("comp:") && !directives.add(name)) {
                throw new TemplateParseException(
                        DiagnosticCode.TEMPLATE_SYNTAX,
                        "Duplicate directive " + attribute.name(),
                        attribute.span());
            }
        }
        AttributeNode branch = directive(element, "comp:case");
        if (branch != null && (parent == null || directive(parent, "comp:switch") == null)) {
            throw new TemplateParseException(DiagnosticCode.TEMPLATE_SYNTAX,
                    "comp:case must be a direct child of an element with comp:switch", branch.span());
        }
        AttributeNode selector = directive(element, "comp:switch");
        if (selector != null) {
            String selectorTarget = element.name().toLowerCase(Locale.ROOT);
            if (selectorTarget.startsWith("comp:") && !selectorTarget.equals("comp:block")) {
                throw new TemplateParseException(DiagnosticCode.TEMPLATE_SYNTAX,
                        "comp:switch must target an ordinary HTML element or comp:block", selector.span());
            }
            if (element.voidElement() || directive(element, "comp:text") != null
                    || directive(element, "comp:utext") != null || directive(element, "comp:raw") != null) {
                throw new TemplateParseException(DiagnosticCode.TEMPLATE_SYNTAX,
                        "comp:switch requires child content and cannot be combined with comp:text, comp:utext or comp:raw",
                        selector.span());
            }
            boolean fallback = false;
            for (TemplateNode child : element.children()) {
                if (!(child instanceof ElementNode candidate)) continue;
                AttributeNode childCase = directive(candidate, "comp:case");
                if (childCase != null && childCase.value().trim().equals("*")) {
                    if (fallback) {
                        throw new TemplateParseException(DiagnosticCode.TEMPLATE_SYNTAX,
                                "A comp:switch can have only one default comp:case", childCase.span());
                    }
                    fallback = true;
                }
            }
        }
        for (TemplateNode child : element.children()) {
            verify(child, element);
        }
    }

    private static AttributeNode directive(ElementNode element, String name) {
        return element.attributes().stream().filter(attribute -> attribute.name().equalsIgnoreCase(name))
                .findFirst().orElse(null);
    }
}
