package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.Test;

/** Nested generic arguments such as {@code Map<String, List<X>>} and user-defined parameterized types. */
final class TemplateTypeValidatorGenericsTest {
    private static final String GROUPS = "java.util.Map<java.lang.String,java.util.List<example.Product>>";
    private static final StaticTypeRegistry TYPES = StaticTypeRegistry.of(List.of(
            new StaticTypeContract("example.Product", List.of(
                    property("name", "java.lang.String"))),
            new StaticTypeContract("example.Page<T>", List.of(
                    property("items", "java.util.List<T>"),
                    property("first", "T"),
                    property("byKey", "java.util.Map<java.lang.String,java.util.List<T>>"),
                    new StaticMemberContract("item", StaticMemberContract.Kind.METHOD, List.of("int"), "T"))),
            new StaticTypeContract("example.Pair<A,B>", List.of(
                    property("left", "A"),
                    property("right", "B"))),
            new StaticTypeContract("example.Box<Item>", List.of(
                    property("content", "Item"),
                    property("all", "java.util.List<Item>"))),
            new StaticTypeContract("example.Ranked<T extends example.Product>", List.of(
                    property("top", "T")))));

    @Test
    void types_each_level_of_a_map_of_lists() {
        String source = """
                <i comp:each="e : ${groups}">
                  <b comp:each="p : ${e.value}" comp:text="${e.key.length + p.name}"></b>
                </i>
                <i comp:each="list : ${groups.values()}">
                  <b comp:each="p : ${list}" comp:text="${p.name}"></b>
                </i>
                <i comp:text="${groups.get('a')[0].name + groups['a'][0].name + groups.a[0].name}"></i>
                <i comp:if="${groups.get('a').isEmpty() or groups.get('a').size() > 1}">x</i>
                """;

        assertEquals(List.of(), validate(Map.of("groups", GROUPS), source).diagnostics());
    }

    @Test
    void reports_unknown_members_at_the_innermost_level() {
        String source = """
                <i comp:each="e : ${groups}"><b comp:each="p : ${e.value}" comp:text="${p.missing}"></b></i>
                <i comp:text="${groups.get('a')[0].missing}"></i>
                <i comp:text="${maps.get('a').get('b').missing}"></i>
                <i comp:each="m : ${listOfMaps}" comp:text="${m.get('a').missing}"></i>
                <i comp:each="e : ${wildcards}"><b comp:each="p : ${e.value}" comp:text="${p.missing}"></b></i>
                """;
        var report = validate(Map.of(
                "groups", GROUPS,
                "maps", "java.util.Map<java.lang.String,java.util.Map<java.lang.String,example.Product>>",
                "listOfMaps", "java.util.List<java.util.Map<java.lang.String,example.Product>>",
                "wildcards", "java.util.Map<java.lang.String,? extends java.util.List<? extends example.Product>>"),
                source);

        assertEquals(5, report.diagnostics().size());
        report.diagnostics().forEach(diagnostic -> {
            assertEquals(DiagnosticCode.UNKNOWN_MEMBER, diagnostic.code());
            assertEquals("example.Product", diagnostic.targetType().orElseThrow());
        });
    }

    @Test
    void checks_nested_keys_against_the_declared_key_type() {
        var report = validate(
                Map.of("groups", GROUPS),
                "<i comp:if=\"${groups.containsKey('a')}\">x</i><i comp:if=\"${groups.containsKey(1)}\">y</i>");

        assertEquals(1, report.diagnostics().size());
    }

    @Test
    void accepts_simple_names_of_jdk_types() {
        var report = validate(
                Map.of("groups", "Map<String, List<example.Product>>"),
                "<i comp:text=\"${groups.get('a')[0].name}\"></i><i comp:text=\"${groups.get('a')[0].missing}\"></i>");

        assertEquals(1, report.diagnostics().size());
        assertEquals(DiagnosticCode.UNKNOWN_MEMBER, report.diagnostics().get(0).code());
    }

    @Test
    void ignores_type_use_annotations_in_signatures() {
        var report = validate(
                Map.of("items", "java.util.List<@example.NonNull example.Product>"),
                "<i comp:each=\"p : ${items}\" comp:text=\"${p.name}\"></i>"
                        + "<i comp:each=\"p : ${items}\" comp:text=\"${p.missing}\"></i>");

        assertEquals(1, report.diagnostics().size());
    }

    @Test
    void substitutes_type_arguments_into_members_of_parameterized_types() {
        String source = """
                <i comp:each="p : ${page.items}" comp:text="${p.name}"></i>
                <i comp:text="${page.first.name + page.item(0).name + page.byKey.get('a')[0].name}"></i>
                <i comp:text="${pages.get('a').first.name}"></i>
                <i comp:text="${pair.left.length + pair.right[0].name}"></i>
                <i comp:text="${nested.first[0].name}"></i>
                """;
        var report = validate(Map.of(
                "page", "example.Page<example.Product>",
                "pages", "java.util.Map<java.lang.String,example.Page<example.Product>>",
                "pair", "example.Pair<java.lang.String,java.util.List<example.Product>>",
                "nested", "example.Page<java.util.List<example.Product>>"),
                source);

        assertEquals(List.of(), report.diagnostics());
        assertEquals(0, report.coverage().dynamicExpressions());
    }

    @Test
    void reports_unknown_members_reached_through_type_arguments() {
        String source = """
                <i comp:text="${page.first.missing}"></i>
                <i comp:text="${page.item(0).missing}"></i>
                <i comp:text="${page.byKey.get('a')[0].missing}"></i>
                <i comp:text="${pair.right[0].missing}"></i>
                """;
        var report = validate(Map.of(
                "page", "example.Page<example.Product>",
                "pair", "example.Pair<java.lang.String,java.util.List<example.Product>>"),
                source);

        assertEquals(4, report.diagnostics().size());
    }

    @Test
    void resolves_type_parameters_whatever_their_name() {
        var report = validate(
                Map.of("box", "example.Box<example.Product>"),
                "<i comp:text=\"${box.content.name + box.all[0].name}\"></i><i comp:text=\"${box.content.missing}\"></i>");

        assertEquals(1, report.diagnostics().size());
        assertEquals(DiagnosticCode.UNKNOWN_MEMBER, report.diagnostics().get(0).code());
    }

    @Test
    void reads_raw_and_wildcard_uses_through_the_declared_bound() {
        var report = validate(
                Map.of("raw", "example.Ranked", "any", "example.Ranked<?>"),
                "<i comp:text=\"${raw.top.name + any.top.name}\"></i>"
                        + "<i comp:text=\"${raw.top.missing}\"></i><i comp:text=\"${any.top.missing}\"></i>");

        assertEquals(2, report.diagnostics().size());
    }

    @Test
    void keeps_unbounded_type_parameters_of_raw_uses_dynamic() {
        var report = validate(Map.of("page", "example.Page"), "<i comp:text=\"${page.first.anything}\"></i>");

        assertEquals(List.of(), report.diagnostics());
        assertEquals(1, report.coverage().dynamicExpressions());
    }

    private static TemplateValidationResult validate(Map<String, String> parameters, String source) {
        ComponentContract component = new ComponentContract(
                "card",
                "example.Card",
                "components/card.html",
                "digest",
                parameters.entrySet().stream()
                        .sorted(Map.Entry.comparingByKey())
                        .map(entry -> new ParameterContract(
                                entry.getKey(),
                                entry.getValue(),
                                true,
                                ParameterContract.DefaultKind.NONE,
                                Optional.empty(),
                                Optional.empty()))
                        .toList(),
                List.of(),
                List.of());
        return new TemplateTypeValidator(TYPES, List.of(component), List.of())
                .validate(List.of(new HtmlTemplateParser().parse(SourceResource.of(
                        "components/card.html", source, ResourceOrigin.APPLICATION, null))));
    }

    private static StaticMemberContract property(String name, String type) {
        return new StaticMemberContract(name, StaticMemberContract.Kind.PROPERTY, List.of(), type);
    }
}
