package dev.harmonia.core.render.program;

import dev.harmonia.core.ast.normalize.DirectiveNormalizer;
import dev.harmonia.core.ast.normalize.ComponentNormalizer;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.CommentNode;
import dev.harmonia.core.ast.template.DoctypeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.ast.template.TextNode;
import dev.harmonia.core.parser.expression.ExpressionParser;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Objects;

/** Converts parsed template nodes into instructions for repeated rendering. */
public final class RenderProgramCompiler {
    private final ExpressionParser expressions;

    public RenderProgramCompiler() {
        this(new ExpressionParser());
    }

    public RenderProgramCompiler(ExpressionParser expressions) {
        this.expressions = Objects.requireNonNull(expressions, "expressions");
    }

    public RenderProgram compile(Template template) {
        Template normalized = new ComponentNormalizer().normalize(new DirectiveNormalizer().normalize(template));
        prepareInterpolations(normalized.nodes());
        return new RenderProgram(normalized, lower(normalized.nodes()));
    }

    private void prepareInterpolations(List<TemplateNode> nodes) {
        for (TemplateNode node : nodes) {
            if (node instanceof TextNode text) {
                expressions.prepareInterpolations(text.text(), text.span());
            } else if (node instanceof ElementNode element) {
                for (AttributeNode attribute : element.attributes()) {
                    expressions.prepareInterpolations(attribute.value(), attribute.span());
                }
                if (element.attributes().stream().noneMatch(attribute -> attribute.name().equalsIgnoreCase("comp:raw"))) {
                    prepareInterpolations(element.children());
                }
            }
        }
    }

    private static List<RenderInstruction> lower(List<TemplateNode> nodes) {
        List<RenderInstruction> instructions = new ArrayList<>();
        for (TemplateNode node : nodes) {
            if (node instanceof TextNode text) {
                instructions.add(new RenderInstruction.Literal(text.text(), text.span()));
            } else if (node instanceof CommentNode comment) {
                instructions.add(new RenderInstruction.Comment(comment.text(), comment.span()));
            } else if (node instanceof DoctypeNode doctype) {
                instructions.add(new RenderInstruction.Doctype(doctype.text(), doctype.span()));
            } else {
                ElementNode element = (ElementNode) node;
                List<RenderInstruction.Directive> directives = element.attributes().stream()
                        .filter(attribute -> attribute.name().toLowerCase(Locale.ROOT).startsWith("comp:"))
                        .map(RenderInstruction.Directive::from)
                        .toList();
                instructions.add(new RenderInstruction.Element(element, directives, lower(element.children())));
            }
        }
        return List.copyOf(instructions);
    }
}
