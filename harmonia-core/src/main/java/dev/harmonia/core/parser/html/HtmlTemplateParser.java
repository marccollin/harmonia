package dev.harmonia.core.parser.html;

import dev.harmonia.core.ast.template.CommentNode;
import dev.harmonia.core.ast.template.DoctypeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.ast.template.TextNode;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.source.SourceResource;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/** Parses Harmonia's supported HTML subset into source-located template nodes. */
public final class HtmlTemplateParser {
    private static final Set<String> VOID_ELEMENTS = Set.of(
            "area", "base", "br", "col", "embed", "hr", "img", "input", "link", "meta", "param", "source", "track", "wbr");

    public Template parse(SourceResource resource) {
        List<TemplateNode> root = new ArrayList<>();
        Deque<OpenElement> elements = new ArrayDeque<>();
        for (HtmlTokenizer.Token token : new HtmlTokenizer().tokenize(resource)) {
            if (token instanceof HtmlTokenizer.Text text) {
                children(root, elements).add(new TextNode(text.text(), text.span()));
            } else if (token instanceof HtmlTokenizer.Comment comment) {
                children(root, elements).add(new CommentNode(comment.text(), comment.span()));
            } else if (token instanceof HtmlTokenizer.Doctype doctype) {
                children(root, elements).add(new DoctypeNode(doctype.text(), doctype.span()));
            } else if (token instanceof HtmlTokenizer.StartTag tag) {
                String normalized = tag.name().toLowerCase(Locale.ROOT);
                boolean isVoid = VOID_ELEMENTS.contains(normalized);
                if (tag.selfClosing() && tag.name().startsWith("comp:")) {
                    throw error("Harmonia elements require explicit closing tags", tag);
                }
                if (tag.selfClosing() && !isVoid) {
                    throw error("Non-void HTML elements require explicit closing tags", tag);
                }
                OpenElement element = new OpenElement(tag.name(), tag.attributes(), isVoid, tag.span());
                children(root, elements).add(element);
                if (!isVoid) {
                    elements.push(element);
                }
            } else if (token instanceof HtmlTokenizer.EndTag endTag) {
                if (elements.isEmpty()) {
                    throw error("Unexpected closing tag </" + endTag.name() + ">", endTag);
                }
                OpenElement element = elements.pop();
                if (!element.name.equalsIgnoreCase(endTag.name())) {
                    throw error(
                            "Mismatched closing tag </" + endTag.name() + "> for <" + element.name + ">",
                            endTag);
                }
                element.close(endTag);
            }
        }
        if (!elements.isEmpty()) {
            OpenElement element = elements.peek();
            throw new TemplateParseException(
                    DiagnosticCode.TEMPLATE_SYNTAX,
                    "Unclosed element <" + element.name + ">",
                    element.span);
        }
        return new Template(resource, freeze(root));
    }

    private static List<TemplateNode> children(List<TemplateNode> root, Deque<OpenElement> elements) {
        return elements.isEmpty() ? root : elements.peek().children;
    }

    private static List<TemplateNode> freeze(List<TemplateNode> nodes) {
        List<TemplateNode> frozen = new ArrayList<>(nodes.size());
        for (TemplateNode node : nodes) {
            frozen.add(node instanceof OpenElement open ? open.freeze() : node);
        }
        return List.copyOf(frozen);
    }

    private static TemplateParseException error(String message, HtmlTokenizer.Token token) {
        return new TemplateParseException(DiagnosticCode.TEMPLATE_SYNTAX, message, token.span());
    }

    private static final class OpenElement implements TemplateNode {
        private final String name;
        private final List<dev.harmonia.core.ast.template.AttributeNode> attributes;
        private final List<TemplateNode> children = new ArrayList<>();
        private final boolean voidElement;
        private final dev.harmonia.core.source.SourceSpan span;
        private HtmlTokenizer.EndTag endTag;

        private OpenElement(
                String name,
                List<dev.harmonia.core.ast.template.AttributeNode> attributes,
                boolean voidElement,
                dev.harmonia.core.source.SourceSpan span) {
            this.name = name;
            this.attributes = attributes;
            this.voidElement = voidElement;
            this.span = span;
        }

        private void close(HtmlTokenizer.EndTag endTag) {
            this.endTag = endTag;
        }

        private ElementNode freeze() {
            dev.harmonia.core.source.SourceSpan completeSpan = endTag == null
                    ? span
                    : new dev.harmonia.core.source.SourceSpan(
                            span.resourcePath(),
                            span.startOffset(),
                            endTag.span().endOffset(),
                            span.startLine(),
                            span.startColumn(),
                            endTag.span().endLine(),
                            endTag.span().endColumn());
            return new ElementNode(name, attributes, HtmlTemplateParser.freeze(children), voidElement, completeSpan);
        }

        @Override
        public dev.harmonia.core.source.SourceSpan span() {
            return span;
        }
    }
}
