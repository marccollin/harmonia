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
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class TemplateTypeValidatorDirectiveTest {
    private static final StaticTypeRegistry TYPES = StaticTypeRegistry.of(List.of(new StaticTypeContract(
            "example.Product",
            List.of(new StaticMemberContract(
                    "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String")))));

    @Test
    void infers_each_items_states_with_bindings_shadowing_and_value_directives() {
        String source = """
                <ul comp:with="products=${products}">
                  <li comp:each="product,state : ${products}"
                      comp:if="${state.first or product.name}"
                      comp:attr-title="${product.name}"
                      comp:class-active="${state.even}"
                      comp:text="${product.name}"></li>
                </ul>
                """;
        var report = validator(
                parameter("products", "java.util.List<example.Product>"))
                .validate(List.of(template(source)));

        assertEquals(List.of(), report.diagnostics());
        assertEquals(6, report.coverage().validExpressions());
    }

    @Test
    void handles_arrays_collections_strings_scalars_custom_state_and_raw_exclusion() {
        String source = """
                <div>
                  <i comp:each="item,s : ${array}" comp:text="${item.name}"></i>
                  <i comp:each="item : ${word}" comp:text="${item.length}"></i>
                  <i comp:each="item : ${scalar}" comp:text="${item.name}"></i>
                  <code comp:raw="true">${scalar.missing}</code>
                </div>
                """;
        var report = validator(
                parameter("array", "example.Product[]"),
                parameter("word", "java.lang.String"),
                parameter("scalar", "example.Product"))
                .validate(List.of(template(source)));

        assertEquals(List.of(), report.diagnostics());
    }

    @Test
    void types_map_entries_with_key_and_value_in_loops() {
        String source = """
                <i comp:each="entry : ${prices}" comp:text="${entry.key.length}"></i>
                <i comp:each="entry : ${byName}" comp:text="${entry.value.name}"></i>
                <i comp:each="entry : ${raw}" comp:text="${entry.anything}"></i>
                """;
        var report = validator(
                parameter("prices", "java.util.Map<java.lang.String,java.lang.Integer>"),
                parameter("byName", "java.util.Map<java.lang.String,example.Product>"),
                parameter("raw", "java.util.Map"))
                .validate(List.of(template(source)));

        assertEquals(List.of(), report.diagnostics());
    }

    @Test
    void types_map_values_as_a_collection_of_the_value_type() {
        var report = validator(parameter("byName", "java.util.Map<java.lang.String,example.Product>"))
                .validate(List.of(template(
                        "<i comp:each=\"p : ${byName.values()}\" comp:text=\"${p.name}\"></i>"
                                + "<i comp:each=\"p : ${byName.values()}\" comp:text=\"${p.missing}\"></i>")));

        assertEquals(1, report.diagnostics().size());
        assertEquals(DiagnosticCode.UNKNOWN_MEMBER, report.diagnostics().get(0).code());
    }

    @Test
    void types_map_contains_key_as_boolean_and_checks_the_key_type() {
        var report = validator(parameter("byName", "java.util.Map<java.lang.String,example.Product>"))
                .validate(List.of(template(
                        "<i comp:if=\"${byName.containsKey('a')}\">x</i>"
                                + "<i comp:if=\"${byName.containsKey(1)}\">y</i>")));

        assertEquals(1, report.diagnostics().size());
    }

    @Test
    void types_map_contains_value_against_the_value_type() {
        var report = validator(parameter("sizes", "java.util.Map<java.lang.String,java.lang.Integer>"))
                .validate(List.of(template(
                        "<i comp:if=\"${sizes.containsValue(5)}\">x</i>"
                                + "<i comp:if=\"${sizes.containsValue('a')}\">y</i>")));

        assertEquals(1, report.diagnostics().size());
    }

    @Test
    void types_map_key_set_get_and_is_empty() {
        var report = validator(parameter("byName", "java.util.Map<java.lang.String,example.Product>"))
                .validate(List.of(template(
                        "<i comp:each=\"k : ${byName.keySet()}\" comp:text=\"${k.missing}\"></i>"
                                + "<i comp:text=\"${byName.get('a').name}\"></i>"
                                + "<i comp:if=\"${byName.isEmpty()}\">x</i>"
                                + "<i comp:text=\"${byName.get('a').missing}\"></i>"
                                + "<i comp:text=\"${byName.get(1)}\"></i>")));

        assertEquals(3, report.diagnostics().size());
    }

    @Test
    void types_list_contains_and_is_empty() {
        var report = validator(parameter("tags", "java.util.List<java.lang.String>"))
                .validate(List.of(template(
                        "<i comp:if=\"${tags.contains('a') and (not tags.isEmpty())}\">x</i>"
                                + "<i comp:if=\"${tags.contains(1)}\">y</i>")));

        assertEquals(1, report.diagnostics().size());
    }

    @Test
    void rejects_unknown_members_on_typed_map_entries() {
        var report = validator(parameter("byName", "java.util.Map<java.lang.String,example.Product>"))
                .validate(List.of(template(
                        "<i comp:each=\"e : ${byName}\" comp:text=\"${e.value.missing}\"></i>"
                                + "<i comp:each=\"e : ${byName}\" comp:text=\"${e.other}\"></i>")));

        assertEquals(2, report.diagnostics().size());
    }

    @Test
    void reports_unknown_loop_element_members_in_scoped_content() {
        var report = validator(parameter("products", "java.util.List<example.Product>"))
                .validate(List.of(template(
                        "<li comp:each=\"product : ${products}\" comp:text=\"${product.missing}\"></li>")));

        assertEquals(DiagnosticCode.UNKNOWN_MEMBER, report.diagnostics().get(0).code());
    }

    @Test
    void validates_switch_and_case_expressions_and_all_branches_without_parsing_default_marker() {
        var report = validator(parameter("product", "example.Product")).validate(List.of(template("""
                <div comp:switch="${product.name}">
                  <i comp:case="${product.name}" comp:text="${product.name}"></i>
                  <i comp:case="*" comp:text="${product.name}"></i>
                </div>
                """)));

        assertEquals(List.of(), report.diagnostics());
        assertEquals(4, report.coverage().validExpressions());

        var invalid = validator(parameter("product", "example.Product")).validate(List.of(template("""
                <div comp:switch="${product.missing}">
                  <i comp:case="${product.missing}">case</i>
                  <i comp:case="*" comp:text="${product.missing}"></i>
                </div>
                """)));
        assertEquals(3, invalid.diagnostics().size());
        invalid.diagnostics().forEach(diagnostic -> assertEquals(DiagnosticCode.UNKNOWN_MEMBER, diagnostic.code()));
    }

    @Test
    void reports_invalid_case_placement_and_duplicate_defaults_in_tier_one() {
        for (String source : List.of(
                "<i comp:case=\"1\"></i>",
                "<div comp:switch=\"1\"><i comp:case=\"*\"></i><i comp:case=\"*\"></i></div>")) {
            var diagnostics = new TemplateValidator().validate(List.of(template(source)), List.of());
            assertEquals(1, diagnostics.size());
            assertEquals(DiagnosticCode.TEMPLATE_SYNTAX, diagnostics.get(0).code());
        }
    }

    private static TemplateTypeValidator validator(ParameterContract... parameters) {
        ComponentContract component = new ComponentContract(
                "card",
                "example.Card",
                "components/card.html",
                "digest",
                List.of(parameters),
                List.of(),
                List.of());
        return new TemplateTypeValidator(TYPES, List.of(component), List.of());
    }

    private static ParameterContract parameter(String name, String type) {
        return new ParameterContract(
                name,
                type,
                true,
                ParameterContract.DefaultKind.NONE,
                Optional.empty(),
                Optional.empty());
    }

    private static dev.harmonia.core.ast.template.Template template(String source) {
        return new HtmlTemplateParser().parse(SourceResource.of(
                "components/card.html", source, ResourceOrigin.APPLICATION, null));
    }
}
