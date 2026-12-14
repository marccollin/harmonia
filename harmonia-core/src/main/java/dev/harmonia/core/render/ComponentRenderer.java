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
import dev.harmonia.core.render.program.RenderInstruction;
import dev.harmonia.core.render.program.RenderProgram;
import java.io.IOException;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/** Resolves a component call entirely from generated registry contracts. */
public final class ComponentRenderer {
    private final Map<String, ComponentContract> contracts;
    private final Map<String, RenderProgram> templates;
    private final RenderProgramExecutor executor;

    public ComponentRenderer(ComponentRegistry registry, Map<String, RenderProgram> templates, RenderProgramExecutor executor) {
        Objects.requireNonNull(registry, "registry");
        this.templates = Map.copyOf(templates);
        this.executor = Objects.requireNonNull(executor, "executor");
        Map<String, ComponentContract> indexed = new LinkedHashMap<>();
        for (ComponentContract contract : registry.components()) indexed.put(contract.name(), contract);
        contracts = Map.copyOf(indexed);
    }

    void renderCall(
            RenderInstruction.Element compiledCall, RenderFrame caller, RenderContext context, Appendable output,
            Map<String, SlotContent> callerSlots)
            throws IOException {
        ElementNode call = compiledCall.target();
        String name = call.name().substring("comp:".length());
        ComponentContract contract = contracts.get(name);
        if (contract == null) throw new RenderingException("Unknown component " + name);
        RenderProgram program = templates.get(contract.templatePath());
        if (program == null) throw new RenderingException("Missing component template " + contract.templatePath());

        Map<String, Object> parameters = parameters(call, contract, caller, context);
        Map<String, SlotContent> slots = slots(compiledCall.children(), contract, caller, context, callerSlots);
        executor.execute(program, context, output, parameters, slots);
    }

    public void render(
            String name, Map<String, ?> suppliedParameters, Map<String, SlotContent> suppliedSlots,
            RenderContext context, Appendable output) throws IOException {
        ComponentContract contract = contracts.get(name);
        if (contract == null) throw new RenderingException("Unknown component " + name);
        RenderProgram program = templates.get(contract.templatePath());
        if (program == null) throw new RenderingException("Missing component template " + contract.templatePath());
        Map<String, Object> parameters = new LinkedHashMap<>(suppliedParameters);
        applyParameterContract(parameters, contract);
        Map<String, SlotContent> slots = new LinkedHashMap<>(suppliedSlots);
        validateSlots(slots, contract);
        executor.execute(program, context, output, parameters, slots);
    }

    private Map<String, Object> parameters(
            ElementNode call, ComponentContract contract, RenderFrame caller, RenderContext context) {
        Map<String, Object> values = new LinkedHashMap<>();
        for (AttributeNode attribute : call.attributes()) {
            if (!attribute.name().startsWith("comp:")) values.put(attribute.name(), value(attribute, caller, context));
        }
        applyParameterContract(values, contract);
        return values;
    }

    private Map<String, SlotContent> slots(
            List<RenderInstruction> children, ComponentContract contract, RenderFrame caller, RenderContext context,
            Map<String, SlotContent> callerSlots) {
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
        SlotContract defaultSlot = contract.slots().stream().filter(slot -> slot.name().equals("default")).findFirst().orElse(null);
        if (!implicit.isEmpty()) {
            if (defaultSlot != null) {
                if (result.containsKey("default")) throw new RenderingException("Default slot has both fill and implicit children");
                result.put("default", content(implicit, caller, context, callerSlots));
            } else {
                result.put("children", content(implicit, caller, context, callerSlots));
            }
        }
        validateSlots(result, contract);
        return result;
    }

    private static void applyParameterContract(Map<String, Object> values, ComponentContract contract) {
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
            if (contract.parameters().stream().noneMatch(parameter -> parameter.name().equals(supplied))) {
                throw new RenderingException("Unknown parameter " + supplied + " for component " + contract.name());
            }
        }
    }

    private static void validateSlots(Map<String, SlotContent> slots, ComponentContract contract) {
        for (String slot : slots.keySet()) {
            if (!slot.equals("children") && contract.slots().stream().noneMatch(declared -> declared.name().equals(slot))) {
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
        return output -> executor.renderInstructions(instructions, caller, context, output, callerSlots);
    }

    /** A fill that only forwards a slot the caller did not receive: the child's own fallback applies, as in Vue. */
    private static boolean isEmptyForward(List<RenderInstruction> instructions, Map<String, SlotContent> callerSlots) {
        RenderInstruction.Element forwarded = null;
        for (RenderInstruction instruction : instructions) {
            if (instruction instanceof RenderInstruction.Literal literal && literal.text().isBlank()) continue;
            if (forwarded != null || !(instruction instanceof RenderInstruction.Element element)
                    || !element.target().name().equalsIgnoreCase("comp:slot")
                    || !element.children().stream().allMatch(child -> child instanceof RenderInstruction.Literal literal
                            && literal.text().isBlank())) {
                return false;
            }
            forwarded = element;
        }
        return forwarded != null && !callerSlots.containsKey(attribute(forwarded.target(), "name"));
    }

    private Object value(AttributeNode attribute, RenderFrame caller, RenderContext context) {
        String source = attribute.value().trim();
        return (source.startsWith("${") || source.startsWith("@{") || source.startsWith("#{")) && source.endsWith("}")
                ? executor.value(attribute, caller, context)
                : attribute.value();
    }

    private static Object literal(String value, String signature) {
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
        return element.attributes().stream().filter(attribute -> attribute.name().equalsIgnoreCase(name))
                .findFirst().map(AttributeNode::value).orElseThrow(() -> new RenderingException("Missing " + name));
    }
}
