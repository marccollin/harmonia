package dev.harmonia.core.render;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.api.render.RenderingException;
import dev.harmonia.api.render.SlotContent;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.render.PreparedPrograms.Interpolation;
import dev.harmonia.core.render.PreparedPrograms.PreparedElement;
import dev.harmonia.core.render.PreparedPrograms.PreparedValue;
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
import java.io.IOException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** Resolves a component call entirely from generated registry contracts. */
public final class ComponentRenderer {
    private final Map<String, Target> targetsByName;
    private final Map<String, Target> targetsByTag;
    private final RenderProgramExecutor executor;

    public ComponentRenderer(ComponentRegistry registry, Map<String, RenderProgram> templates, RenderProgramExecutor executor) {
        Objects.requireNonNull(registry, "registry");
        this.executor = Objects.requireNonNull(executor, "executor");
        Map<String, RenderProgram> programs = Map.copyOf(templates);
        Map<String, Target> byName = new LinkedHashMap<>();
        Map<String, Target> byTag = new LinkedHashMap<>();
        for (ComponentContract contract : registry.components()) {
            Target target = new Target(contract, programs.get(contract.templatePath()));
            byName.put(contract.name(), target);
            byTag.put("comp:" + contract.name(), target);
        }
        targetsByName = Map.copyOf(byName);
        targetsByTag = Map.copyOf(byTag);
    }

    /** Everything about a component that depends only on its contract and template, resolved once. */
    private record Target(ComponentContract contract, RenderProgram program, Set<String> parameterNames,
            Set<String> slotNames, boolean hasDefaultSlot) {
        Target(ComponentContract contract, RenderProgram program) {
            this(contract, program, names(contract.parameters().stream().map(ParameterContract::name).toList()),
                    names(contract.slots().stream().map(SlotContract::name).toList()),
                    contract.slots().stream().anyMatch(slot -> slot.name().equals("default")));
        }

        private static Set<String> names(List<String> values) {
            return Set.copyOf(values);
        }

        RenderProgram requireProgram() {
            if (program == null) throw new RenderingException("Missing component template " + contract.templatePath());
            return program;
        }
    }

    /** The contract of the component called {@code name}, or null when the registry has none. */
    ComponentContract contract(String name) {
        Target target = targetsByName.get(name);
        return target == null ? null : target.contract();
    }

    /** The program that renders component {@code name}, or null. */
    RenderProgram program(String name) {
        Target target = targetsByName.get(name);
        return target == null ? null : target.program();
    }

    void renderCall(
            RenderInstruction.Element compiledCall, PreparedElement meta, RenderFrame caller, RenderContext context,
            Appendable output, Map<String, SlotContent> callerSlots)
            throws IOException {
        renderCall(compiledCall, meta, caller, context, output, callerSlots, null);
    }

    /**
     * {@code precomputed} holds, by position among the non-{@code comp:} attributes, parameter values the
     * generated code already evaluated, or {@code FAIL} where the interpreter must evaluate them.
     */
    void renderCall(
            RenderInstruction.Element compiledCall, PreparedElement meta, RenderFrame caller, RenderContext context,
            Appendable output, Map<String, SlotContent> callerSlots, Object[] precomputed)
            throws IOException {
        ElementNode call = compiledCall.target();
        PreparedPrograms.CallSite site = meta.callSite();
        CallPlan plan = site != null && site.plan instanceof CallPlan cached ? cached : null;
        Target target = plan != null ? plan.target() : targetsByTag.get(call.name());
        if (target == null) throw new RenderingException("Unknown component " + call.name().substring("comp:".length()));
        RenderProgram program = target.requireProgram();
        if (plan == null) {
            plan = plan(compiledCall, meta, target);
        }
        Map<String, Object> parameters = plan.parameters() != null
                ? planned(plan.parameters(), plan.defaults(), plan.keys(), caller, context, precomputed)
                : parameters(call, target, caller, context);
        Map<String, SlotContent> slots = plan.slots() != null
                ? planned(plan.slots(), caller, context, callerSlots)
                : slots(compiledCall.children(), target, caller, context, callerSlots);
        executor.execute(program, context, output, parameters, slots);
    }

    /**
     * Call-site data that never changes between renders. Anything that would raise a contract error, or
     * that depends on the slots the caller received, is left out so the general path reports it unchanged.
     */
    /** {@code keys} are the parameter names followed by the default names, shared by every call of the site. */
    private record CallPlan(Target target, Param[] parameters, Default[] defaults, String[] keys, SlotPlan slots) {
    }

    private record Param(
            String name, AttributeNode attribute, boolean expression, PreparedValue prepared, Interpolation interpolation) {
    }

    private record Default(String name, Object value) {
    }

    private record SlotPlan(String[] names, List<List<RenderInstruction>> contents) {
    }

    private CallPlan plan(RenderInstruction.Element compiledCall, PreparedElement meta, Target target) {
        PreparedPrograms.CallSite site = meta.callSite();
        ElementNode call = compiledCall.target();
        Default[][] defaults = new Default[1][];
        Param[] parameters = planParameters(call, meta, target, defaults);
        String[] keys = null;
        if (parameters != null) {
            keys = new String[parameters.length + defaults[0].length];
            for (int index = 0; index < parameters.length; index++) keys[index] = parameters[index].name();
            for (int index = 0; index < defaults[0].length; index++) keys[parameters.length + index] = defaults[0][index].name();
        }
        CallPlan plan = new CallPlan(target, parameters, defaults[0], keys, planSlots(compiledCall.children(), target));
        if (site != null) site.plan = plan;
        return plan;
    }

    private static Param[] planParameters(ElementNode call, PreparedElement meta, Target target, Default[][] defaults) {
        List<Param> params = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        List<AttributeNode> attributes = call.attributes();
        for (int index = 0; index < attributes.size(); index++) {
            AttributeNode attribute = attributes.get(index);
            String name = attribute.name();
            if (name.startsWith("comp:")) continue;
            if (!seen.add(name) || !target.parameterNames().contains(name)) return null;
            boolean expression = isExpression(attribute.value());
            PreparedValue prepared = expression && index < meta.attributes().size()
                    ? meta.attributes().get(index).value() : null;
            Interpolation interpolation = !expression && Interpolator.hasExpression(attribute.value())
                    && index < meta.attributes().size() ? meta.attributes().get(index).interpolation() : null;
            // Interned so that lookups with the string literals of generated renderers match by identity.
            params.add(new Param(name.intern(), attribute, expression, prepared, interpolation));
        }
        List<Default> missing = new ArrayList<>();
        for (ParameterContract parameter : target.contract().parameters()) {
            if (seen.contains(parameter.name())) continue;
            try {
                if (parameter.defaultKind() == ParameterContract.DefaultKind.LITERAL) {
                    missing.add(new Default(parameter.name().intern(),
                            literal(parameter.defaultValue().orElseThrow(), parameter.typeSignature())));
                } else if (parameter.defaultKind() == ParameterContract.DefaultKind.NULL) {
                    missing.add(new Default(parameter.name().intern(), null));
                } else if (parameter.required()) {
                    return null;
                }
            } catch (RuntimeException failure) {
                return null;
            }
        }
        defaults[0] = missing.toArray(new Default[0]);
        return params.toArray(new Param[0]);
    }

    private static SlotPlan planSlots(List<RenderInstruction> children, Target target) {
        List<String> names = new ArrayList<>();
        List<List<RenderInstruction>> contents = new ArrayList<>();
        List<RenderInstruction> implicit = new ArrayList<>();
        for (RenderInstruction instruction : children) {
            if (instruction instanceof RenderInstruction.Element fill && fill.target().name().equalsIgnoreCase("comp:fill")) {
                String slot = null;
                for (AttributeNode attribute : fill.target().attributes()) {
                    if (attribute.name().equalsIgnoreCase("slot")) {
                        slot = attribute.value();
                        break;
                    }
                }
                if (slot == null || forwardedSlot(fill.children()) != null || names.contains(slot)
                        || !(slot.equals("children") || target.slotNames().contains(slot))) {
                    return null;
                }
                names.add(slot.intern());
                contents.add(fill.children());
            } else {
                implicit.add(instruction);
            }
        }
        if (!implicit.isEmpty()) {
            String slot = target.hasDefaultSlot() ? "default" : "children";
            if (names.contains(slot)) return null;
            names.add(slot);
            contents.add(implicit);
        }
        for (SlotContract slot : target.contract().slots()) {
            if (slot.required() && !names.contains(slot.name())) return null;
        }
        return new SlotPlan(names.toArray(new String[0]), List.copyOf(contents));
    }

    private Map<String, Object> planned(
            Param[] params, Default[] defaults, String[] keys, RenderFrame caller, RenderContext context,
            Object[] precomputed) {
        int size = keys.length;
        if (defaults.length == 0 && precomputed != null && precomputed.length == size && complete(precomputed)) {
            // Generated code evaluated every parameter into a fresh array: use it as the values directly.
            return new PackedMap<>(keys, precomputed, size);
        }
        Object[] values = new Object[size];
        for (int index = 0; index < params.length; index++) {
            Param param = params[index];
            Object value;
            if (precomputed != null && precomputed[index] != CompiledRuntime.FAIL) {
                value = precomputed[index];
            } else if (!param.expression()) {
                value = Interpolator.hasExpression(param.attribute().value())
                        ? executor.interpolate(param.attribute(), param.interpolation(), caller, context)
                        : param.attribute().value();
            } else if (param.prepared() != null) {
                value = executor.value(param.prepared(), caller, context);
            } else {
                value = executor.value(param.attribute(), caller, context);
            }
            values[index] = value;
        }
        for (int index = 0; index < defaults.length; index++) {
            values[params.length + index] = defaults[index].value();
        }
        return new PackedMap<>(keys, values, size);
    }

    private static boolean complete(Object[] precomputed) {
        for (Object value : precomputed) {
            if (value == CompiledRuntime.FAIL) return false;
        }
        return true;
    }

    private Map<String, SlotContent> planned(
            SlotPlan plan, RenderFrame caller, RenderContext context, Map<String, SlotContent> callerSlots) {
        String[] names = plan.names();
        Object[] contents = new Object[names.length];
        for (int index = 0; index < names.length; index++) {
            contents[index] = content(plan.contents().get(index), caller, context, callerSlots);
        }
        return new PackedMap<>(names, contents, names.length);
    }

    private static boolean isExpression(String value) {
        return Interpolator.isSingleExpression(value);
    }

    public void render(
            String name, Map<String, ?> suppliedParameters, Map<String, SlotContent> suppliedSlots,
            RenderContext context, Appendable output) throws IOException {
        Target target = targetsByName.get(name);
        if (target == null) throw new RenderingException("Unknown component " + name);
        RenderProgram program = target.requireProgram();
        Map<String, Object> parameters = new LinkedHashMap<>(suppliedParameters);
        applyParameterContract(parameters, target);
        Map<String, SlotContent> slots = new LinkedHashMap<>(suppliedSlots);
        validateSlots(slots, target);
        executor.execute(program, context, output, parameters, slots);
    }

    private Map<String, Object> parameters(
            ElementNode call, Target target, RenderFrame caller, RenderContext context) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (AttributeNode attribute : call.attributes()) {
            if (!attribute.name().startsWith("comp:")) values.put(attribute.name(), value(attribute, caller, context));
        }
        applyParameterContract(values, target);
        return values;
    }

    private Map<String, SlotContent> slots(
            List<RenderInstruction> children, Target target, RenderFrame caller, RenderContext context,
            Map<String, SlotContent> callerSlots) {
        ComponentContract contract = target.contract();
        Map<String, SlotContent> result = new LinkedHashMap<>();
        List<RenderInstruction> implicit = new java.util.ArrayList<>();
        for (RenderInstruction instruction : children) {
            if (instruction instanceof RenderInstruction.Element compiledFill
                    && compiledFill.target().name().equalsIgnoreCase("comp:fill")) {
                ElementNode fill = compiledFill.target();
                String slot = attribute(fill, "slot");
                if (isEmptyForward(compiledFill.children(), callerSlots)) {
                    if (result.containsKey(slot)) throw new RenderingException("Duplicate fill " + slot + " for component " + contract.name());
                    continue;
                }
                if (result.put(slot, content(compiledFill.children(), caller, context, callerSlots)) != null) {
                    throw new RenderingException("Duplicate fill " + slot + " for component " + contract.name());
                }
            } else {
                implicit.add(instruction);
            }
        }
        if (!implicit.isEmpty()) {
            if (target.hasDefaultSlot()) {
                if (result.containsKey("default")) throw new RenderingException("Default slot has both fill and implicit children");
                result.put("default", content(implicit, caller, context, callerSlots));
            } else {
                result.put("children", content(implicit, caller, context, callerSlots));
            }
        }
        validateSlots(result, target);
        return result;
    }

    private static void applyParameterContract(Map<String, Object> values, Target target) {
        ComponentContract contract = target.contract();
        for (ParameterContract parameter : contract.parameters()) {
            if (!values.containsKey(parameter.name())) {
                if (parameter.defaultKind() == ParameterContract.DefaultKind.LITERAL) {
                    values.put(parameter.name(), literal(parameter.defaultValue().orElseThrow(), parameter.typeSignature()));
                } else if (parameter.defaultKind() == ParameterContract.DefaultKind.NULL) {
                    values.put(parameter.name(), null);
                } else if (parameter.required()) {
                    throw new RenderingException("Missing required parameter " + parameter.name() + " for component " + contract.name());
                }
            }
        }
        for (String supplied : values.keySet()) {
            if (!target.parameterNames().contains(supplied)) {
                throw new RenderingException("Unknown parameter " + supplied + " for component " + contract.name());
            }
        }
    }

    private static void validateSlots(Map<String, SlotContent> slots, Target target) {
        ComponentContract contract = target.contract();
        for (String slot : slots.keySet()) {
            if (!slot.equals("children") && !target.slotNames().contains(slot)) {
                throw new RenderingException("Unknown slot " + slot + " for component " + contract.name());
            }
        }
        for (SlotContract slot : contract.slots()) {
            if (slot.required() && !slots.containsKey(slot.name())) {
                throw new RenderingException("Missing required slot " + slot.name() + " for component " + contract.name());
            }
        }
    }

    private SlotContent content(
            List<RenderInstruction> instructions, RenderFrame caller, RenderContext context, Map<String, SlotContent> callerSlots) {
        return output -> executor.renderSlotContent(instructions, caller, context, output, callerSlots);
    }

    /** A fill that only forwards a slot the caller did not receive: the child's own fallback applies, as in Vue. */
    private static boolean isEmptyForward(List<RenderInstruction> instructions, Map<String, SlotContent> callerSlots) {
        RenderInstruction.Element forwarded = forwardedSlot(instructions);
        return forwarded != null && !callerSlots.containsKey(attribute(forwarded.target(), "name"));
    }

    /** The single empty {@code comp:slot} a fill consists of, or {@code null} when the fill has other content. */
    private static RenderInstruction.Element forwardedSlot(List<RenderInstruction> instructions) {
        RenderInstruction.Element forwarded = null;
        for (RenderInstruction instruction : instructions) {
            if (instruction instanceof RenderInstruction.Literal literal && literal.text().isBlank()) continue;
            if (forwarded != null || !(instruction instanceof RenderInstruction.Element element)
                    || !element.target().name().equalsIgnoreCase("comp:slot")
                    || !onlyBlankLiterals(element.children())) {
                return null;
            }
            forwarded = element;
        }
        return forwarded;
    }

    private static boolean onlyBlankLiterals(List<RenderInstruction> instructions) {
        for (RenderInstruction child : instructions) {
            if (!(child instanceof RenderInstruction.Literal literal) || !literal.text().isBlank()) return false;
        }
        return true;
    }

    private Object value(AttributeNode attribute, RenderFrame caller, RenderContext context) {
        if (isExpression(attribute.value())) {
            return executor.value(attribute, caller, context);
        }
        return Interpolator.hasExpression(attribute.value())
                ? executor.interpolate(attribute, null, caller, context)
                : attribute.value();
    }

    static Object literal(String value, String signature) {
        return switch (signature) {
            case "boolean", "java.lang.Boolean" -> Boolean.valueOf(value);
            case "byte", "java.lang.Byte" -> Byte.valueOf(value);
            case "short", "java.lang.Short" -> Short.valueOf(value);
            case "int", "java.lang.Integer" -> Integer.valueOf(value);
            case "long", "java.lang.Long" -> Long.valueOf(value);
            case "float", "java.lang.Float" -> Float.valueOf(value);
            case "double", "java.lang.Double" -> Double.valueOf(value);
            default -> value;
        };
    }

    private static String attribute(ElementNode element, String name) {
        for (AttributeNode attribute : element.attributes()) {
            if (attribute.name().equalsIgnoreCase(name)) return attribute.value();
        }
        throw new RenderingException("Missing " + name);
    }
}
