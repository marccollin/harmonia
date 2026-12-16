package dev.harmonia.core.validation;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.diagnostic.DiagnosticSeverity;
import dev.harmonia.core.diagnostic.ValidationDiagnostic;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds each component graph cycle once, with every participating call location. */
public final class ComponentCycleDetector {
    public List<ValidationDiagnostic> detect(List<Template> templates, List<ComponentContract> components) {
        Map<String, Template> byPath = new HashMap<>();
        for (Template template : templates) {
            byPath.put(template.resource().logicalPath(), template);
        }
        Map<String, List<Edge>> graph = new LinkedHashMap<>();
        Set<String> known = components.stream().map(ComponentContract::name).collect(java.util.stream.Collectors.toSet());
        for (ComponentContract component : components.stream().sorted(Comparator.comparing(ComponentContract::name)).toList()) {
            Template template = byPath.get(component.templatePath());
            List<Edge> edges = template == null ? List.of() : calls(template.nodes(), known);
            graph.put(component.name(), edges.stream().sorted(Comparator.comparing(Edge::target)).toList());
        }
        List<ValidationDiagnostic> result = new ArrayList<>();
        Set<String> completed = new HashSet<>();
        for (String root : graph.keySet()) {
            walk(root, graph, new ArrayList<>(), new ArrayList<>(), completed, result);
        }
        return List.copyOf(result);
    }

    private static void walk(
            String current,
            Map<String, List<Edge>> graph,
            List<String> chain,
            List<Edge> edges,
            Set<String> completed,
            List<ValidationDiagnostic> result) {
        int cycleStart = chain.indexOf(current);
        if (cycleStart >= 0) {
            List<String> cycle = new ArrayList<>(chain.subList(cycleStart, chain.size()));
            cycle.add(current);
            List<Edge> cycleEdges = new ArrayList<>(edges.subList(cycleStart, edges.size()));
            if (cycle.get(0).equals(cycle.stream().min(String::compareTo).orElseThrow())) {
                result.add(new ValidationDiagnostic(
                        DiagnosticCode.COMPONENT_CYCLE,
                        DiagnosticSeverity.ERROR,
                        String.join(" -> ", cycle),
                        cycleEdges.get(0).span(),
                        java.util.Optional.of(cycle.get(0)),
                        java.util.Optional.empty(),
                        cycleEdges.stream().map(Edge::span).toList()));
            }
            return;
        }
        if (!completed.add(current)) {
            return;
        }
        chain.add(current);
        for (Edge edge : graph.getOrDefault(current, List.of())) {
            edges.add(edge);
            walk(edge.target(), graph, chain, edges, completed, result);
            edges.remove(edges.size() - 1);
        }
        chain.remove(chain.size() - 1);
    }

    private static List<Edge> calls(List<TemplateNode> nodes, Set<String> known) {
        List<Edge> calls = new ArrayList<>();
        for (TemplateNode node : nodes) {
            if (node instanceof ElementNode element) {
                String name = element.name();
                if (name.regionMatches(true, 0, "comp:", 0, 5)
                        && !name.equalsIgnoreCase("comp:slot")
                        && !name.equalsIgnoreCase("comp:block")
                        && !name.equalsIgnoreCase("comp:fill")) {
                    String target = name.substring(5);
                    if (known.contains(target)) calls.add(new Edge(target, element.span()));
                }
                calls.addAll(calls(element.children(), known));
            }
        }
        return calls;
    }

    private record Edge(String target, SourceSpan span) {
    }
}
