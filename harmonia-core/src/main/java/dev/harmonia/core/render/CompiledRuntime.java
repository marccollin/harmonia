package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.expression.ExpressionEvaluator;
import dev.harmonia.core.render.PreparedPrograms.EachSpec;
import dev.harmonia.core.render.PreparedPrograms.PreparedDirective;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.program.RenderInstruction;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * Resolves, for one generated renderer, the instructions it did not inline. Site numbers are the
 * pre-order positions of the instructions in the source program.
 */
public final class CompiledRuntime {
    private final RenderProgramExecutor executor;
    private final ValueResolver resolver;
    private final RenderPreparation preparation;
    private final Interpolator interpolator;
    private final StartTagWriter tags;
    private final RenderInstruction[] sites;
    private final PreparedElement[] metas;
    private final Map<Integer, RenderPreparation.WithSpec> withSpecs = new java.util.concurrent.ConcurrentHashMap<>();

    CompiledRuntime(
            RenderProgramExecutor executor, ValueResolver resolver, RenderPreparation preparation,
            Interpolator interpolator, StartTagWriter tags, List<RenderInstruction> program) {
        this.executor = executor;
        this.resolver = resolver;
        this.preparation = preparation;
        this.interpolator = interpolator;
        this.tags = tags;
        List<RenderInstruction> flattened = new ArrayList<>();
        sites(program, flattened);
        this.sites = flattened.toArray(RenderInstruction[]::new);
        this.metas = new PreparedElement[sites.length];
        for (int index = 0; index < sites.length; index++) {
            if (sites[index] instanceof RenderInstruction.Element element) {
                metas[index] = resolver.prepared().elements().get(element.target());
            }
        }
    }

    /** Pre-order flattening shared by the generator and the runtime. */
    static void sites(List<RenderInstruction> instructions, List<RenderInstruction> into) {
        for (RenderInstruction instruction : instructions) {
            into.add(instruction);
            if (instruction instanceof RenderInstruction.Element element) {
                sites(element.children(), into);
            }
        }
    }

    RenderInstruction site(int index) {
        return sites[index];
    }

    /** Renders the component call of {@code site}; {@code parameters} are values evaluated by generated code. */
    public void call(
            int site, Object[] parameters, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, dev.harmonia.api.render.SlotContent> slots) throws IOException {
        executor.renderCall((RenderInstruction.Element) sites[site], metas[site], frame, context, output, slots,
                parameters);
    }

    /** The name of the slot rendered by the {@code comp:slot} element of {@code site}. */
    public String slotName(int site) {
        for (AttributeNode attribute : ((RenderInstruction.Element) sites[site]).target().attributes()) {
            if (attribute.name().equalsIgnoreCase("name")) {
                return attribute.value();
            }
        }
        throw new dev.harmonia.api.render.RenderingException("Slot missing name");
    }

    int siteCount() {
        return sites.length;
    }

    /** Renders the instruction of {@code site} with the interpreter. */
    public void interpret(
            int site, RenderFrame frame, RenderContext context, Appendable output,
            Map<String, dev.harmonia.api.render.SlotContent> slots) throws IOException {
        executor.renderInstructions(List.of(sites[site]), frame, context, output, slots);
    }

    /** Renders a text node that contains expressions. */
    public void literal(int site, RenderFrame frame, RenderContext context, Appendable output) throws IOException {
        RenderInstruction.Literal literal = (RenderInstruction.Literal) sites[site];
        output.append(interpolator.interpolate(
                literal.text(), literal.span(), frame, context, false, false,
                resolver.prepared().interpolations().get(literal)));
    }

    /** Evaluates binding {@code index} of the {@code comp:with} of {@code site} with the interpreter. */
    public Object withValue(int site, int index, RenderFrame frame, RenderContext context) {
        AttributeNode attribute = metas[site].with().attribute();
        RenderPreparation.WithSpec specification = withSpec(site);
        return resolver.value(specification.sources()[index], attribute.span(), frame, context);
    }

    /** Marks the frame before the bindings of a {@code comp:with} are pushed. */
    public int withMark(RenderFrame frame) {
        return frame.mark();
    }

    /** Makes one evaluated {@code comp:with} binding visible to the next ones and to interpreted code. */
    public void pushWith(int site, int index, Object value, RenderFrame frame) {
        frame.pushOwned(java.util.Collections.singletonMap(withSpec(site).names()[index], value));
    }

    public void withRelease(RenderFrame frame, int mark) {
        frame.release(mark);
    }

    private RenderPreparation.WithSpec withSpec(int site) {
        return withSpecs.computeIfAbsent(site, key -> preparation.with(metas[key].with().attribute()));
    }

    /** Evaluates the {@code comp:each} source of {@code site}. */
    public List<?> eachValues(int site, RenderFrame frame, RenderContext context) {
        PreparedElement meta = metas[site];
        PreparedDirective each = meta.eachDirective();
        EachSpec specification = meta.each() != null ? meta.each() : preparation.each(each.attribute(), false);
        Object source = specification.expression() == null
                ? resolver.value(specification.source(), each.attribute().span(), frame, context)
                : resolver.value(
                        specification.expression(), specification.source(), each.attribute().span(), frame, context);
        return IterationSupport.iterable(source);
    }

    public RenderFrame.IterationScope pushEach(int site, RenderFrame frame) {
        PreparedElement meta = metas[site];
        EachSpec specification = meta.each() != null
                ? meta.each()
                : preparation.each(meta.eachDirective().attribute(), false);
        return frame.pushIteration(specification.item(), specification.state());
    }

    public RenderFrame.IterationState state(int index, int count) {
        return RenderFrame.IterationState.at(index, count);
    }

    /** Whether the element passes its {@code comp:if} and {@code comp:unless} directives. */
    public boolean renders(int site, RenderFrame frame, RenderContext context) {
        PreparedElement meta = metas[site];
        PreparedDirective condition = meta.condition();
        if (condition != null && !ExpressionEvaluator.truthy(value(condition, frame, context))) {
            return false;
        }
        PreparedDirective unless = meta.unless();
        return unless == null || !ExpressionEvaluator.truthy(value(unless, frame, context));
    }

    public void startTag(int site, RenderFrame frame, RenderContext context, Appendable output) throws IOException {
        ElementNode element = ((RenderInstruction.Element) sites[site]).target();
        tags.writeStart(element, metas[site], frame, context, output);
    }

    /** Renders the interpolated value of attribute {@code index}, unescaped. */
    public String attr(int site, int index, RenderFrame frame, RenderContext context) {
        AttributeNode attribute = attribute(site, index);
        return interpolator.interpolate(
                attribute.value(), attribute.span(), frame, context, true, false,
                metas[site].attributes().get(index).interpolation());
    }

    /** Renders a {@code comp:attr-*} value, or returns null when the attribute must be omitted. */
    public String dynamicAttr(int site, int index, RenderFrame frame, RenderContext context) {
        AttributeNode attribute = attribute(site, index);
        Object dynamic = resolver.value(attribute, frame, context);
        if (dynamic == null || Boolean.FALSE.equals(dynamic)) {
            return null;
        }
        String rendered = ExpressionEvaluator.string(dynamic);
        return attribute.value().trim().startsWith("@{") ? Escapers.url(rendered) : rendered;
    }

    /** Evaluates a {@code comp:class-*} condition. */
    public boolean flag(int site, int index, RenderFrame frame, RenderContext context) {
        return ExpressionEvaluator.truthy(resolver.value(attribute(site, index), frame, context));
    }

    private AttributeNode attribute(int site, int index) {
        return ((RenderInstruction.Element) sites[site]).target().attributes().get(index);
    }

    public void text(int site, RenderFrame frame, RenderContext context, Appendable output) throws IOException {
        Escapers.appendText(output, ExpressionEvaluator.string(value(metas[site].text(), frame, context)));
    }

    public void utext(int site, RenderFrame frame, RenderContext context, Appendable output) throws IOException {
        output.append(ExpressionEvaluator.string(value(metas[site].utext(), frame, context)));
    }

    /** Returned by generated expression code where the interpreter would see an unresolved value. */
    public static final Object FAIL = ExpressionEvaluator.UNRESOLVED_VALUE;

    /** Reads a variable bound before the renderer started, or {@link #FAIL} when it is missing. */
    public Object root(RenderFrame frame, String name) {
        return frame.get(name, FAIL);
    }

    public Object read(ExpressionEvaluator.PropertySite site, Object target) {
        return resolver.evaluator().readProperty(site, target);
    }

    public List<?> iterable(Object source) {
        return IterationSupport.iterable(source);
    }

    /** Evaluates the {@code comp:switch} selector of {@code site}. */
    public Object selector(int site, RenderFrame frame, RenderContext context) {
        return value(metas[site].switchOn(), frame, context);
    }

    /** Evaluates the {@code comp:case} value of {@code site}. */
    public Object branch(int site, RenderFrame frame, RenderContext context) {
        return value(metas[site].branch(), frame, context);
    }

    public static boolean sameValue(Object selected, Object candidate) {
        return ExpressionEvaluator.equalValues(selected, candidate);
    }

    /** Evaluates the {@code comp:if} (0) or {@code comp:unless} (1) directive of {@code site}. */
    public boolean test(int site, int directive, RenderFrame frame, RenderContext context) {
        PreparedElement meta = metas[site];
        return ExpressionEvaluator.truthy(value(directive == 0 ? meta.condition() : meta.unless(), frame, context));
    }

    /**
     * Renders interpolation part {@code part} of a text node ({@code attribute} &lt; 0) or of an
     * attribute, before text escaping.
     */
    public String part(int site, int attribute, int part, RenderFrame frame, RenderContext context) {
        PreparedPrograms.Interpolation interpolation = attribute < 0
                ? resolver.prepared().interpolations().get(sites[site])
                : metas[site].attributes().get(attribute).interpolation();
        PreparedPrograms.InterpolationValue value =
                (PreparedPrograms.InterpolationValue) interpolation.parts().get(part);
        String text = ExpressionEvaluator.string(resolver.value(value.value(), frame, context));
        return value.url() ? Escapers.url(text) : text;
    }

    public static boolean truthy(Object value) {
        return ExpressionEvaluator.truthy(value);
    }

    public static String string(Object value) {
        return ExpressionEvaluator.string(value);
    }

    public static Object not(Object value) {
        return !ExpressionEvaluator.truthy(value);
    }

    public static Object equal(Object left, Object right) {
        return ExpressionEvaluator.equalValues(left, right);
    }

    /** The value of a {@code comp:attr-*} attribute, or null when it must be omitted. */
    public static String attributeValue(Object value) {
        return value == null || Boolean.FALSE.equals(value) ? null : ExpressionEvaluator.string(value);
    }

    private Object value(PreparedDirective directive, RenderFrame frame, RenderContext context) {
        return directive.value() == null
                ? resolver.value(directive.attribute(), frame, context)
                : resolver.value(directive.value(), frame, context);
    }
}
