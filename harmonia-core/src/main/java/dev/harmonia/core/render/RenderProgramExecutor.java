package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.parser.expression.ExpressionParser;
import dev.harmonia.core.render.PreparedPrograms.Interpolation;
import dev.harmonia.core.render.PreparedPrograms.EachSpec;
import dev.harmonia.core.render.PreparedPrograms.ElementKind;
import dev.harmonia.core.render.PreparedPrograms.PreparedDirective;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
import dev.harmonia.core.source.SourceSpan;
import java.io.IOException;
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
    private volatile Map<RenderProgram, BoundProgram> compiled = Map.of();

    private record BoundProgram(CompiledProgram program, CompiledRuntime runtime) {
    }

    private record BoundFragment(CompiledProgram program, CompiledRuntime runtime, int index, int length) {
    }

    private volatile Map<RenderInstruction, BoundFragment> fragments = Map.of();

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

    /**
     * Routes programs to their generated renderer. A renderer is used only when it was generated from
     * the exact source and instruction layout of the program; any other program stays interpreted.
     */
    public int bind(Map<String, RenderProgram> programs, Iterable<? extends dev.harmonia.api.registry.CompiledTemplate> templates) {
        Map<RenderProgram, BoundProgram> bound = new java.util.IdentityHashMap<>();
        Map<RenderInstruction, BoundFragment> boundFragments = new java.util.IdentityHashMap<>();
        for (dev.harmonia.api.registry.CompiledTemplate template : templates) {
            RenderProgram program = programs.get(template.templatePath());
            if (program == null || !(template instanceof CompiledProgram generated)
                    || !template.sourceDigest().equals(program.template().resource().sha256())) {
                continue;
            }
            CompiledRuntime runtime = new CompiledRuntime(
                    this, resolver, preparation, interpolator, tags, program.instructions());
            if (runtime.siteCount() == generated.siteCount()) {
                bound.put(program, new BoundProgram(generated, runtime));
                for (int index = 0; index < generated.fragmentCount(); index++) {
                    boundFragments.put(runtime.site(generated.fragmentSite(index)),
                            new BoundFragment(generated, runtime, index, generated.fragmentLength(index)));
                }
            }
        }
        link(bound);
        fragments = boundFragments;
        compiled = bound;
        return bound.size();
    }

    /**
     * Links the direct component calls of each bound renderer. A callee is linked only when the component of that
     * name renders with a bound renderer of the expected generated class, from the same class loader, its
     * contract is the one the caller was generated against, and it reads the parameter values in the order the
     * caller passes them; otherwise those calls go through the runtime.
     */
    private void link(Map<RenderProgram, BoundProgram> bound) {
        ComponentRenderer renderer = componentRenderer;
        for (BoundProgram caller : bound.values()) {
            int count = caller.program().calleeCount();
            if (count == 0) continue;
            CompiledProgram[] programs = new CompiledProgram[count];
            CompiledRuntime[] runtimes = new CompiledRuntime[count];
            for (int index = 0; index < count && renderer != null; index++) {
                String name = caller.program().calleeName(index);
                dev.harmonia.api.registry.ComponentContract contract = renderer.contract(name);
                RenderProgram program = renderer.program(name);
                BoundProgram callee = program == null ? null : bound.get(program);
                if (contract == null || callee == null
                        || !CompiledCalls.fingerprint(contract).equals(caller.program().calleeFingerprint(index))
                        || !callee.program().getClass().getName().equals(caller.program().calleeClass(index))
                        // Values are passed by position: the component must read them in the caller's order.
                        || !caller.program().calleeParameters(index).equals(callee.program().directParameters())
                        || callee.program().getClass().getClassLoader() != caller.program().getClass().getClassLoader()) {
                    continue;
                }
                programs[index] = callee.program();
                runtimes[index] = callee.runtime();
            }
            caller.runtime().link(programs, runtimes);
        }
    }

    String interpolate(AttributeNode attribute, Interpolation prepared, RenderFrame frame, RenderContext context) {
        return interpolator.interpolate(attribute.value(), attribute.span(), frame, context, true, false, prepared);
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
        RenderFrame frame = RenderFrame.layered(context.variables(), variables);
        BoundProgram bound = compiled.get(program);
        if (bound != null) {
            bound.program().run(bound.runtime(), frame, context, output, slots);
            return;
        }
        renderInstructions(program.instructions(), frame, context, output, slots);
    }

    /** Renders the content of a slot, using its generated fragment when the list is one the generator knew. */
    void renderSlotContent(
            List<RenderInstruction> instructions, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, SlotContent> slots)
            throws IOException {
        if (!instructions.isEmpty()) {
            BoundFragment fragment = fragments.get(instructions.get(0));
            if (fragment != null && fragment.length() == instructions.size()) {
                fragment.program().runFragment(fragment.index(), fragment.runtime(), frame, context, output, slots);
                return;
            }
        }
        renderInstructions(instructions, frame, context, output, slots);
    }

    void renderCall(
            RenderInstruction.Element call, PreparedElement meta, RenderFrame frame, RenderContext context,
            Appendable output, Map<String, SlotContent> slots, Object[] parameters)
            throws IOException {
        if (componentRenderer == null) throw new RenderingException("Component rendering is unavailable");
        componentRenderer.renderCall(call, meta, frame, context, output, slots, parameters);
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
                } else if (meta.kind() == ElementKind.CALL && !hasDirectives(meta)) {
                    renderCall(compiledElement, meta, frame, context, output, slots);
                } else {
                    renderElement(compiledElement, prepared, meta, frame, context, output, false, slots);
                }
            }
        }
    }

    private static boolean hasDirectives(PreparedElement meta) {
        return meta.eachDirective() != null || meta.with() != null || meta.condition() != null || meta.unless() != null;
    }

    private void renderCall(
            RenderInstruction.Element compiledElement, PreparedElement meta, RenderFrame frame, RenderContext context,
            Appendable output, Map<String, SlotContent> slots) throws IOException {
        if (componentRenderer == null) throw new RenderingException("Component rendering is unavailable");
        componentRenderer.renderCall(compiledElement, meta, frame, context, output, slots);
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
                    scope.set(values.get(index), index, count);
                    renderElement(compiledElement, prepared, meta, frame, context, output, true, slots);
                }
            }
            return;
        }
        PreparedDirective with = meta.with();
        if (with != null) {
            int mark = resolver.pushBindings(with.attribute(), frame, context);
            try {
                renderElementWithoutWith(compiledElement, prepared, meta, frame, context, output, slots);
            } finally {
                frame.release(mark);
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
        if (meta.kind() == ElementKind.CALL) {
            renderCall(compiledElement, meta, frame, context, output, slots);
            return;
        }
        if (meta.kind() == ElementKind.BLOCK) {
            if (meta.switchOn() != null) {
                renderSwitch(compiledElement, meta.switchOn(), frame, context, output, slots);
            } else {
                renderInstructions(compiledElement.children(), frame, context, output, slots);
            }
            return;
        }
        PreparedDirective rawDirective = meta.raw();
        boolean raw = rawDirective != null && ExpressionEvaluator.truthy(value(rawDirective, frame, context));
        tags.writeStart(element, prepared, frame, context, output);
        if (!element.voidElement()) {
            PreparedDirective text = meta.text();
            PreparedDirective unescaped = meta.utext();
            if (text != null) {
                Escapers.appendText(output, ExpressionEvaluator.string(value(text, frame, context)));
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
