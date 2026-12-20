package dev.harmonia.core.render;

import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.SlotContent;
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
    private final RenderPreparation.WithSpec[] withSpecs;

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
        this.withSpecs = new RenderPreparation.WithSpec[sites.length];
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

    private static final CompiledProgram[] NO_CALLEES = new CompiledProgram[0];
    private CompiledProgram[] callees = NO_CALLEES;
    private CompiledRuntime[] calleeRuntimes = new CompiledRuntime[0];

    /** Set once by the executor while binding, before the renderers are published. */
    void link(CompiledProgram[] programs, CompiledRuntime[] runtimes) {
        callees = programs;
        calleeRuntimes = runtimes;
    }

    /**
     * The renderer linked for direct calls to callee {@code index}, or null when the engine did not link it: the
     * component then renders through {@link #call}.
     */
    public CompiledProgram callee(int index) {
        return index < callees.length ? callees[index] : null;
    }

    /** The runtime of the renderer returned by {@link #callee}. */
    public CompiledRuntime calleeRuntime(int index) {
        return calleeRuntimes[index];
    }

    /** The frame a component renders in: context variables under its parameters, as for {@link #call}. */
    public RenderFrame componentFrame(RenderContext context, String[] names, Object[] values) {
        return RenderFrame.layered(context.variables(), new PackedMap<>(names, values, names.length));
    }

    /** The slots of a direct call; {@code names} are shared by every call of the site. */
    public Map<String, SlotContent> slots(String[] names, SlotContent[] contents) {
        return new PackedMap<>(names, contents, names.length);
    }

    /** The value of a literal parameter default, converted as for {@link #call}. */
    public static Object parameterDefault(String value, String typeSignature) {
        return ComponentRenderer.literal(value, typeSignature);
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

    /** Opens the layer holding the {@code comp:with} bindings of {@code site}; close it when the element is done. */
    public RenderFrame.WithScope openWith(int site, RenderFrame frame) {
        return frame.pushWith(withSpec(site).names());
    }

    private RenderPreparation.WithSpec withSpec(int site) {
        RenderPreparation.WithSpec specification = withSpecs[site];
        if (specification == null) {
            specification = preparation.with(metas[site].with().attribute());
            withSpecs[site] = specification;
        }
        return specification;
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

    /**
     * Writes {@code value} as escaped text. The text of a JDK number or boolean cannot contain a character
     * that needs escaping, so it is written without scanning it.
     */
    public static void appendText(Appendable output, Object value) throws IOException {
        if (value instanceof String text) {
            // The common case first: a string is always scanned, so it skips the type checks below.
            Escapers.appendText(output, text);
            return;
        }
        String text = string(value);
        if (plain(value)) {
            output.append(text);
        } else {
            Escapers.appendText(output, text);
        }
    }

    /** Writes {@code text}, the text of {@code value}, escaped as text, or as is when {@link #plain}. */
    public static void appendText(Appendable output, Object value, String text) throws IOException {
        if (!(value instanceof String) && plain(value)) {
            output.append(text);
        } else {
            Escapers.appendText(output, text);
        }
    }

    /** Writes {@code text}, the text of {@code value}, escaped for a double-quoted attribute, or as is. */
    public static void appendAttribute(Appendable output, Object value, String text) throws IOException {
        if (!(value instanceof String) && plain(value)) {
            output.append(text);
        } else {
            Escapers.appendAttribute(output, text, '"');
        }
    }

    /**
     * Whether the text of {@code value} needs no escaping: it is exactly a JDK number or boolean, whose text is
     * made of digits, signs, a decimal point, an exponent, {@code NaN}, {@code Infinity}, {@code true} or
     * {@code false}. Subclasses and any other type are escaped.
     */
    static boolean plain(Object value) {
        if (value == null) {
            return false;
        }
        Class<?> type = value.getClass();
        return type == Integer.class || type == Long.class || type == java.math.BigDecimal.class
                || type == Boolean.class || type == Double.class || type == Short.class || type == Byte.class
                || type == Float.class || type == java.math.BigInteger.class;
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
