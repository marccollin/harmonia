package dev.harmonia.core.render.program;

import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.source.SourceSpan;
import java.util.List;
import java.util.Objects;

/** An immutable operation in a compiled render program. */
public sealed interface RenderInstruction permits RenderInstruction.Literal, RenderInstruction.Comment,
        RenderInstruction.Doctype, RenderInstruction.Element {
    SourceSpan span();

    record Literal(String text, SourceSpan span) implements RenderInstruction {
        public Literal {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(span, "span");
        }
    }

    record Comment(String text, SourceSpan span) implements RenderInstruction {
        public Comment {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(span, "span");
        }
    }

    record Doctype(String text, SourceSpan span) implements RenderInstruction {
        public Doctype {
            Objects.requireNonNull(text, "text");
            Objects.requireNonNull(span, "span");
        }
    }

    record Element(ElementNode target, List<Directive> directives, List<RenderInstruction> children)
            implements RenderInstruction {
        public Element {
            Objects.requireNonNull(target, "target");
            directives = List.copyOf(directives);
            children = List.copyOf(children);
        }

        @Override
        public SourceSpan span() {
            return target.span();
        }
    }

    record Directive(String name, String argument, SourceSpan span) {
        public Directive {
            Objects.requireNonNull(name, "name");
            Objects.requireNonNull(argument, "argument");
            Objects.requireNonNull(span, "span");
        }

        static Directive from(AttributeNode attribute) {
            return new Directive(attribute.name(), attribute.value(), attribute.span());
        }
    }
}
