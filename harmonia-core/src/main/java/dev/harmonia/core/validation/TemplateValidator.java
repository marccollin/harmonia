package dev.harmonia.core.validation;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.core.ast.normalize.DirectiveNormalizer;
import dev.harmonia.core.ast.template.AttributeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.diagnostic.DiagnosticSeverity;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.parser.html.TemplateParseException;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Performs deterministic tier-1 directive structure and component contract validation. */
public final class TemplateValidator {
    public List<ValidationDiagnostic> validate(List<Template> templates, List<ComponentContract> components) {
        Map<String, ComponentContract> contracts = contracts(components);
        List<ValidationDiagnostic> diagnostics = new ArrayList<>();
        for (Template template : templates.stream()
                .sorted(Comparator.comparing(value -> value.resource().logicalPath()))
                .toList()) {
            try {
                new DirectiveNormalizer().normalize(template);
            } catch (TemplateParseException exception) {
                diagnostics.add(error(exception.code(), exception.getMessage(), exception.span(), null, null));
            }
            validateNodes(template.nodes(), contracts, diagnostics, null);
        }
        return List.copyOf(diagnostics);
    }

    public List<SlotContract> slots(Template template) {
        Map<String, SlotContract> slots = new LinkedHashMap<>();
        collectSlots(template.nodes(), slots);
        return List.copyOf(slots.values());
    }

    private static Map<String, ComponentContract> contracts(List<ComponentContract> components) {
        Map<String, ComponentContract> contracts = new HashMap<>();
        for (ComponentContract component : components.stream().sorted(Comparator.comparing(ComponentContract::name)).toList()) {
            ComponentContract existing = contracts.putIfAbsent(component.name(), component);
            if (existing != null) {
                throw new IllegalArgumentException("duplicate component name '" + component.name() + "'");
            }
        }
        return contracts;
    }

    private static void collectSlots(List<TemplateNode> nodes, Map<String, SlotContract> slots) {
        for (TemplateNode node : nodes) {
            if (!(node instanceof ElementNode element)) {
                continue;
            }
            if (element.name().equalsIgnoreCase("comp:slot")) {
                String name = attribute(element, "name");
                if (name == null || name.isBlank()) {
                    throw new IllegalArgumentException(location(element.span()) + " missing slot name");
                }
                boolean fallback = element.children().stream().anyMatch(child -> !(child instanceof dev.harmonia.core.ast.template.TextNode text)
                        || !text.text().isBlank());
                boolean required = "true".equalsIgnoreCase(attribute(element, "required"));
                if (required && fallback) {
                    throw new IllegalArgumentException(location(element.span()) + " required slot cannot have fallback content");
                }
                if (slots.putIfAbsent(name, new SlotContract(name, required, fallback)) != null) {
                    throw new IllegalArgumentException(location(element.span()) + " duplicate slot " + name);
                }
            }
            collectSlots(element.children(), slots);
        }
    }

    private static void validateNodes(
            List<TemplateNode> nodes,
            Map<String, ComponentContract> contracts,
            List<ValidationDiagnostic> diagnostics,
            ElementNode parent) {
        for (TemplateNode node : nodes) {
            if (!(node instanceof ElementNode element)) {
                continue;
            }
            String name = element.name().toLowerCase(java.util.Locale.ROOT);
            if (name.equals("comp:fill") && (parent == null || componentName(parent).isEmpty())) {
                diagnostics.add(error(
                        DiagnosticCode.TEMPLATE_SYNTAX,
                        "fill elements must be direct children of a component call",
                        element.span(),
                        null,
                        attribute(element, "slot")));
            } else if (componentName(element).isPresent()) {
                validateCall(element, componentName(element).orElseThrow(), contracts, diagnostics);
            }
            validateNodes(element.children(), contracts, diagnostics, element);
        }
    }

    private static void validateCall(
            ElementNode call,
            String name,
            Map<String, ComponentContract> contracts,
            List<ValidationDiagnostic> diagnostics) {
        ComponentContract contract = contracts.get(name);
        if (contract == null) {
            diagnostics.add(error(
                    DiagnosticCode.UNKNOWN_COMPONENT, "unknown component '" + name + "'", call.span(), name, name));
            return;
        }
        Set<String> supplied = new HashSet<>();
        for (AttributeNode parameter : call.attributes()) {
            if (parameter.name().startsWith("comp:")) {
                continue;
            }
            if (!supplied.add(parameter.name()) || contract.parameters().stream()
                    .noneMatch(declared -> declared.name().equals(parameter.name()))) {
                diagnostics.add(error(
                        DiagnosticCode.UNKNOWN_PARAMETER,
                        "unknown parameter '" + parameter.name() + "' for component '" + name + "'",
                        parameter.span(),
                        name,
                        parameter.name()));
            }
        }
        for (var parameter : contract.parameters()) {
            if (parameter.required() && !supplied.contains(parameter.name())) {
                diagnostics.add(error(
                        DiagnosticCode.MISSING_PARAMETER,
                        "missing required parameter '" + parameter.name() + "' for component '" + name + "'",
                        call.span(),
                        name,
                        parameter.name()));
            }
        }
        Set<String> suppliedSlots = new HashSet<>();
        boolean implicitChildren = false;
        for (TemplateNode child : call.children()) {
            if (child instanceof ElementNode fill && fill.name().equalsIgnoreCase("comp:fill")) {
                String slot = attribute(fill, "slot");
                if (slot == null || slot.isBlank() || !suppliedSlots.add(slot)
                        || contract.slots().stream().noneMatch(declared -> declared.name().equals(slot))) {
                    diagnostics.add(error(
                            DiagnosticCode.UNKNOWN_SLOT,
                            "unknown or duplicate slot '" + slot + "' for component '" + name + "'",
                            fill.span(),
                            name,
                            slot));
                }
            } else if (!(child instanceof dev.harmonia.core.ast.template.TextNode text && text.text().isBlank())) {
                implicitChildren = true;
            }
        }
        if (implicitChildren) {
            boolean defaultSlot = contract.slots().stream().anyMatch(slot -> slot.name().equals("default"));
            if (defaultSlot) {
                if (!suppliedSlots.add("default")) {
                    diagnostics.add(error(
                            DiagnosticCode.UNKNOWN_SLOT,
                            "default slot has both an explicit fill and implicit children",
                            call.span(),
                            name,
                            "default"));
                }
            }
        }
        for (SlotContract slot : contract.slots()) {
            if (slot.required() && !suppliedSlots.contains(slot.name())) {
                diagnostics.add(error(
                        DiagnosticCode.MISSING_SLOT,
                        "missing required slot '" + slot.name() + "' for component '" + name + "'",
                        call.span(),
                        name,
                        slot.name()));
            }
        }
    }

    private static java.util.Optional<String> componentName(ElementNode element) {
        String name = element.name();
        if (!name.regionMatches(true, 0, "comp:", 0, "comp:".length())
                || name.equalsIgnoreCase("comp:slot")
                || name.equalsIgnoreCase("comp:fill")) {
            return java.util.Optional.empty();
        }
        return java.util.Optional.of(name.substring("comp:".length()));
    }

    private static String attribute(ElementNode element, String name) {
        return element.attributes().stream()
                .filter(attribute -> attribute.name().equalsIgnoreCase(name))
                .findFirst()
                .map(AttributeNode::value)
                .orElse(null);
    }

    private static ValidationDiagnostic error(
            DiagnosticCode code, String message, SourceSpan span, String component, String subject) {
        return new ValidationDiagnostic(
                code, DiagnosticSeverity.ERROR, message, span,
                java.util.Optional.ofNullable(component), java.util.Optional.ofNullable(subject), List.of());
    }

    private static String location(SourceSpan span) {
        return span.resourcePath() + ":" + span.startLine() + ":" + span.startColumn();
    }
}
