package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.render.PreparedPrograms.EachSpec;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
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
                if (element.name().equalsIgnoreCase("comp:slot")) {
                    String name = element.attributes().stream().filter(a -> a.name().equalsIgnoreCase("name"))
                            .findFirst().map(AttributeNode::value).orElseThrow(() -> new RenderingException("Slot missing name"));
                    SlotContent supplied = slots.get(name);
                    if (supplied == null) renderInstructions(compiledElement.children(), frame, context, output, slots);
                    else supplied.render(output);
                } else if (element.name().startsWith("comp:") && !element.name().equalsIgnoreCase("comp:fill")) {
                    if (componentRenderer == null) throw new RenderingException("Component rendering is unavailable");
                    componentRenderer.renderCall(compiledElement, frame, context, output, slots);
                } else {
                    renderElement(compiledElement, frame, context, output, false, slots);
                }
            }
        }
    }

    private void renderElement(
            RenderInstruction.Element compiledElement, RenderFrame frame, RenderContext context, Appendable output, boolean repeating,
            Map<String, SlotContent> slots)
            throws IOException {
        ElementNode element = compiledElement.target();
        PreparedElement prepared = resolver.prepared().elements().get(element);
        Map<String, AttributeNode> directives = prepared == null ? RenderPreparation.directives(element) : prepared.directives();
        AttributeNode each = directives.get("comp:each");
        if (!repeating && each != null) {
            EachSpec specification = prepared == null ? preparation.each(each, false) : prepared.each();
            Object source = specification.expression() == null
                    ? resolver.value(specification.source(), each.span(), frame, context)
                    : resolver.value(specification.expression(), specification.source(), each.span(), frame, context);
            List<?> values = IterationSupport.iterable(source);
            int count = values.size();
            try (RenderFrame.IterationScope scope = frame.pushIteration(specification.item(), specification.state())) {
                for (int index = 0; index < count; index++) {
                    scope.set(values.get(index), RenderFrame.IterationState.at(index, count));
                    renderElement(compiledElement, frame, context, output, true, slots);
                }
            }
            return;
        }
        AttributeNode with = directives.get("comp:with");
        if (with != null) {
            Map<String, Object> locals = resolver.bindings(with, frame, context);
            RenderFrame.Scope scope = frame.push(locals);
            try {
                renderElementWithoutWith(compiledElement, directives, frame, context, output, slots);
            } finally {
                scope.close();
            }
            return;
        }
        renderElementWithoutWith(compiledElement, directives, frame, context, output, slots);
    }

    private void renderElementWithoutWith(
            RenderInstruction.Element compiledElement,
            Map<String, AttributeNode> directives,
            RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots) throws IOException {
        ElementNode element = compiledElement.target();
        AttributeNode condition = directives.get("comp:if");
        if (condition != null && !ExpressionEvaluator.truthy(resolver.value(condition, frame, context))) {
            return;
        }
        AttributeNode unless = directives.get("comp:unless");
        if (unless != null && ExpressionEvaluator.truthy(resolver.value(unless, frame, context))) {
            return;
        }
        boolean raw = directives.containsKey("comp:raw")
                && ExpressionEvaluator.truthy(resolver.value(directives.get("comp:raw"), frame, context));
        tags.writeStart(element, resolver.prepared().elements().get(element), frame, context, output);
        if (!element.voidElement()) {
            AttributeNode text = directives.get("comp:text");
            AttributeNode unescaped = directives.get("comp:utext");
            if (text != null) {
                output.append(Escapers.text(ExpressionEvaluator.string(resolver.value(text, frame, context))));
            } else if (unescaped != null) {
                output.append(ExpressionEvaluator.string(resolver.value(unescaped, frame, context)));
            } else if (raw) {
                tags.writeLiteral(compiledElement.children(), output);
            } else if (directives.containsKey("comp:switch")) {
                renderSwitch(compiledElement, directives.get("comp:switch"), frame, context, output, slots);
            } else {
                renderInstructions(compiledElement.children(), frame, context, output, slots);
            }
            output.append("</").append(element.name()).append(">");
        }
    }

    private void renderSwitch(
            RenderInstruction.Element compiledElement, AttributeNode selector, RenderFrame frame, RenderContext context,
            Appendable output, Map<String, SlotContent> slots) throws IOException {
        Object selectedValue = resolver.value(selector, frame, context);
        RenderInstruction.Element selected = null;
        RenderInstruction.Element fallback = null;
        for (RenderInstruction child : compiledElement.children()) {
            if (!(child instanceof RenderInstruction.Element candidateInstruction)) continue;
            ElementNode candidate = candidateInstruction.target();
            AttributeNode branch = directivesFor(candidate).get("comp:case");
            if (branch == null) continue;
            if (branch.value().trim().equals("*")) {
                fallback = candidateInstruction;
            } else if (selected == null && ExpressionEvaluator.equalValues(
                    selectedValue, resolver.value(branch, frame, context))) {
                selected = candidateInstruction;
            }
        }
        if (selected == null) selected = fallback;
        for (RenderInstruction child : compiledElement.children()) {
            if (child instanceof RenderInstruction.Element candidate) {
                if (directivesFor(candidate.target()).containsKey("comp:case") && candidate != selected) {
                    continue;
                }
            }
            renderInstructions(List.of(child), frame, context, output, slots);
        }
    }

    private Map<String, AttributeNode> directivesFor(ElementNode element) {
        PreparedElement prepared = resolver.prepared().elements().get(element);
        return prepared == null ? RenderPreparation.directives(element) : prepared.directives();
    }
}
