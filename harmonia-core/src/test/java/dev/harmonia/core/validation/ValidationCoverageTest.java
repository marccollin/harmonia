package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class ValidationCoverageTest {
    @Test
    void counts_valid_invalid_and_dynamic_top_level_expressions_deterministically() {
        StaticTypeRegistry types = StaticTypeRegistry.of(List.of(new StaticTypeContract(
                "example.Product",
                List.of(new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String")))));
        ComponentContract component = new ComponentContract(
                "card",
                "example.Card",
                "components/card.html",
                "digest",
                List.of(
                        parameter("product", "example.Product"),
                        parameter("dynamic", "java.lang.Object")),
                List.of(),
                List.of());
        var template = new HtmlTemplateParser().parse(SourceResource.of(
                "components/card.html",
                "<p>${product.name}</p><p>${product.missing}</p><p>${dynamic.missing}</p>",
                ResourceOrigin.APPLICATION,
                null));

        ValidationCoverage coverage =
                new TemplateTypeValidator(types, List.of(component), List.of())
                        .validate(List.of(template)).coverage();

        assertEquals(1, coverage.validExpressions());
        assertEquals(1, coverage.invalidExpressions());
        assertEquals(1, coverage.dynamicExpressions());
        assertEquals(
                List.of(DynamicReason.OBJECT_TYPE),
                coverage.dynamicReasons().keySet().stream().toList());
    }

    @Test
    void computes_the_dynamic_share_of_checked_expressions() {
        assertEquals(0, ValidationCoverage.empty().dynamicPercent());
        assertEquals(25, new ValidationCoverage(2, 1, 1, java.util.Map.of(DynamicReason.OBJECT_TYPE, 1)).dynamicPercent());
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
}
