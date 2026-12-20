package dev.harmonia.core.render;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.SlotContract;
import java.util.Map;

/**
 * What the build knows about component calls when it generates a renderer: the contract of the component the
 * template belongs to, if any, and the components of the same build whose renderers it may call directly.
 *
 * @param self the contract of the component rendered by this template, or null for a page
 * @param callees by component name, the components whose generated renderer exists in this build
 */
public record CompiledCalls(ComponentContract self, Map<String, Callee> callees) {
    public CompiledCalls {
        callees = Map.copyOf(callees);
    }

    /** No component information: every call goes through the runtime. */
    public static CompiledCalls none() {
        return new CompiledCalls(null, Map.of());
    }

    /** A component that can be called directly, and the generated class that renders it. */
    public record Callee(ComponentContract contract, String className) {
    }

    /**
     * The parts of a contract a direct call depends on: parameters with their type, requirement and default, and
     * slots, each sorted by name. The engine compares it with the contract it actually loaded before linking a
     * call. Order is left out, since generated registries sort parameters by name and the runtime looks them up
     * by name; the order of the values of a direct call is checked separately, against the component's
     * {@link CompiledProgram#directParameters}.
     */
    public static String fingerprint(ComponentContract contract) {
        StringBuilder result = new StringBuilder(contract.name()).append('|').append(contract.templatePath());
        java.util.List<ParameterContract> parameters = new java.util.ArrayList<>(contract.parameters());
        parameters.sort(java.util.Comparator.comparing(ParameterContract::name));
        java.util.List<SlotContract> slots = new java.util.ArrayList<>(contract.slots());
        slots.sort(java.util.Comparator.comparing(SlotContract::name));
        for (ParameterContract parameter : parameters) {
            result.append("|p:").append(parameter.name()).append(':').append(parameter.typeSignature())
                    .append(':').append(parameter.required()).append(':').append(parameter.defaultKind())
                    .append(':').append(parameter.defaultValue().map(value -> value.length() + ":" + value).orElse("-"));
        }
        for (SlotContract slot : slots) {
            result.append("|s:").append(slot.name()).append(':').append(slot.required());
        }
        return result.toString();
    }
}
