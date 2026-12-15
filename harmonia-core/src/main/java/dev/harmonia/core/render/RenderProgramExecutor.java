package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.render.PreparedPrograms.EachSpec;
import dev.harmonia.core.render.PreparedPrograms.ElementKind;
import dev.harmonia.core.render.PreparedPrograms.PreparedDirective;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
import dev.harmonia.core.source.SourceSpan;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Executes prepared render instructions while resolving values and writing escaped markup.
 *
 * <p>The only exception is {@code comp:utext}, which, like Thymeleaf's {@code th:utext}, writes its
 * value without escaping; callers must pass trusted, already-sanitized content.
 */
public final class RenderProgramExecutor {
    private final ValueResolver resolver;
    private final RenderPreparation preparation;
    private final Interpolator interpolator;
    private final StartTagWriter tags;
    private volatile ComponentRenderer componentRenderer;

    public RenderProgramExecutor(ExpressionEvaluator evaluator) {
        this(evaluator, new ExpressionParser());
    }

    public RenderProgramExecutor(ExpressionEvaluator evaluator, ExpressionParser expressions) {
        this.resolver = new ValueResolver(evaluator, expressions);
        this.preparation = new RenderPreparation(expressions);
        this.interpolator = new Interpolator(resolver);
        this.tags = new StartTagWriter(resolver, interpolator);
    }

    public void execute(RenderProgram program, RenderContext context, Appendable output) throws IOException {
        execute(program, context, output, context.variables(), Map.of());
    }

    public void setComponentRenderer(ComponentRenderer componentRenderer) {
        this.componentRenderer = componentRenderer;
    }

    public void prepare(Iterable<RenderProgram> programs) {
        resolver.publish(preparation.prepare(programs));
    }

    Object value(AttributeNode attribute, RenderFrame frame, RenderContext context) {
        return resolver.value(attribute, frame, context);
    }

    Object value(PreparedPrograms.PreparedValue prepared, RenderFrame frame, RenderContext context) {
        return resolver.value(prepared, frame, context);
    }

    void execute(
            RenderProgram program, RenderContext context, Appendable output, Map<String, Object> variables,
            Map<String, SlotContent> slots)
            throws IOException {
        Map<String, Object> values = new LinkedHashMap<>(context.variables());
        values.putAll(variables);
        renderInstructions(program.instructions(), new RenderFrame(values), context, output, slots);
    }

    void renderInstructions(
            List<RenderInstruction> instructions, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots)
            throws IOException {
        for (RenderInstruction instruction : instructions) {
            if (instruction instanceof RenderInstruction.Literal literal) {
                if (Interpolator.hasExpression(literal.text())) {
                    output.append(interpolator.interpolate(
                            literal.text(), literal.span(), frame, context, false, false,
                            resolver.prepared().interpolations().get(literal)));
                } else {
                    output.append(literal.text());
                }
            } else if (instruction instanceof RenderInstruction.Comment comment) {
                output.append(comment.text());
            } else if (instruction instanceof RenderInstruction.Doctype doctype) {
                output.append(doctype.text());
            } else {
                RenderInstruction.Element compiledElement = (RenderInstruction.Element) instruction;
                ElementNode element = compiledElement.target();
                PreparedElement prepared = resolver.prepared().elements().get(element);
                PreparedElement meta = prepared != null ? prepared : RenderPreparation.unprepared(element);
                if (meta.kind() == ElementKind.SLOT) {
                    String name = element.attributes().stream().filter(a -> a.name().equalsIgnoreCase("name"))
                            .findFirst().map(AttributeNode::value).orElseThrow(() -> new RenderingException("Slot missing name"));
                    SlotContent supplied = slots.get(name);
                    if (supplied == null) renderInstructions(compiledElement.children(), frame, context, output, slots);
                    else supplied.render(output);
                } else if (meta.kind() == ElementKind.CALL) {
                    if (componentRenderer == null) throw new RenderingException("Component rendering is unavailable");
                    componentRenderer.renderCall(compiledElement, meta, frame, context, output, slots);
                } else {
                    renderElement(compiledElement, prepared, meta, frame, context, output, false, slots);
                }
            }
        }
    }

    private Object value(PreparedDirective directive, RenderFrame frame, RenderContext context) {
        return directive.value() == null
                ? resolver.value(directive.attribute(), frame, context)
                : resolver.value(directive.value(), frame, context);
    }

    private void renderElement(
            RenderInstruction.Element compiledElement, PreparedElement prepared, PreparedElement meta, RenderFrame frame,
            RenderContext context, Appendable output, boolean repeating, Map<String, SlotContent> slots)
            throws IOException {
        PreparedDirective each = meta.eachDirective();
        if (!repeating && each != null) {
            EachSpec specification = meta.each() != null ? meta.each() : preparation.each(each.attribute(), false);
            SourceSpan span = each.attribute().span();
            Object source = specification.expression() == null
                    ? resolver.value(specification.source(), span, frame, context)
                    : resolver.value(specification.expression(), specification.source(), span, frame, context);
            List<?> values = IterationSupport.iterable(source);
            int count = values.size();
            try (RenderFrame.IterationScope scope = frame.pushIteration(specification.item(), specification.state())) {
                for (int index = 0; index < count; index++) {
                    scope.set(values.get(index), RenderFrame.IterationState.at(index, count));
                    renderElement(compiledElement, prepared, meta, frame, context, output, true, slots);
                }
            }
            return;
        }
        PreparedDirective with = meta.with();
        if (with != null) {
            Map<String, Object> locals = resolver.bindings(with.attribute(), frame, context);
            RenderFrame.Scope scope = frame.push(locals);
            try {
                renderElementWithoutWith(compiledElement, prepared, meta, frame, context, output, slots);
            } finally {
                scope.close();
            }
            return;
        }
        renderElementWithoutWith(compiledElement, prepared, meta, frame, context, output, slots);
    }

    private void renderElementWithoutWith(
            RenderInstruction.Element compiledElement, PreparedElement prepared, PreparedElement meta,
            RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots) throws IOException {
        ElementNode element = compiledElement.target();
        PreparedDirective condition = meta.condition();
        if (condition != null && !ExpressionEvaluator.truthy(value(condition, frame, context))) {
            return;
        }
        PreparedDirective unless = meta.unless();
        if (unless != null && ExpressionEvaluator.truthy(value(unless, frame, context))) {
            return;
        }
        PreparedDirective rawDirective = meta.raw();
        boolean raw = rawDirective != null && ExpressionEvaluator.truthy(value(rawDirective, frame, context));
        tags.writeStart(element, prepared, frame, context, output);
        if (!element.voidElement()) {
            PreparedDirective text = meta.text();
            PreparedDirective unescaped = meta.utext();
            if (text != null) {
                output.append(Escapers.text(ExpressionEvaluator.string(value(text, frame, context))));
            } else if (unescaped != null) {
                output.append(ExpressionEvaluator.string(value(unescaped, frame, context)));
            } else if (raw) {
                tags.writeLiteral(compiledElement.children(), output);
            } else if (meta.switchOn() != null) {
                renderSwitch(compiledElement, meta.switchOn(), frame, context, output, slots);
            } else {
                renderInstructions(compiledElement.children(), frame, context, output, slots);
            }
            output.append("</").append(element.name()).append(">");
        }
    }

    private void renderSwitch(
            RenderInstruction.Element compiledElement, PreparedDirective selector, RenderFrame frame, RenderContext context,
            Appendable output, Map<String, SlotContent> slots) throws IOException {
        Object selectedValue = value(selector, frame, context);
        RenderInstruction.Element selected = null;
        RenderInstruction.Element fallback = null;
        for (RenderInstruction child : compiledElement.children()) {
            if (!(child instanceof RenderInstruction.Element candidateInstruction)) continue;
            PreparedDirective branch = metaFor(candidateInstruction.target()).branch();
            if (branch == null) continue;
            if (branch.attribute().value().trim().equals("*")) {
                fallback = candidateInstruction;
            } else if (selected == null && ExpressionEvaluator.equalValues(
                    selectedValue, value(branch, frame, context))) {
                selected = candidateInstruction;
            }
        }
        if (selected == null) selected = fallback;
        for (RenderInstruction child : compiledElement.children()) {
            if (child instanceof RenderInstruction.Element candidate) {
                if (metaFor(candidate.target()).branch() != null && candidate != selected) {
                    continue;
                }
            }
            renderInstructions(List.of(child), frame, context, output, slots);
        }
    }

    private PreparedElement metaFor(ElementNode element) {
        PreparedElement prepared = resolver.prepared().elements().get(element);
        return prepared != null ? prepared : RenderPreparation.unprepared(element);
    }
}
