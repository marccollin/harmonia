package dev.harmonia.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.validation.TemplateTypeValidator;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

final class Tier2ExpressionValidationTest {
    @Test
    void validates_complete_expression_chains_in_shared_fixtures() {
        StaticTypeRegistry types = StaticTypeRegistry.of(List.of(new StaticTypeContract(
                "fixture.Product",
                List.of(
                        new StaticMemberContract(
                                "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String"),
                        new StaticMemberContract(
                                "label",
                                StaticMemberContract.Kind.METHOD,
                                List.of("java.lang.String"),
                                "java.lang.String")))));
        ComponentContract component = new ComponentContract(
                "catalog",
                "fixture.Catalog",
                "tier2/complete.html",
                "digest",
                List.of(new ParameterContract(
                        "products",
                        "java.util.List<fixture.Product>",
                        true,
                        ParameterContract.DefaultKind.NONE,
                        Optional.empty(),
                        Optional.empty())),
                List.of(),
                List.of());
        var template = new HtmlTemplateParser().parse(SourceResource.of(
                "tier2/complete.html",
                "<p comp:each=\"product : ${products}\" "
                        + "comp:text=\"${product.label(product.name) + products.size()}\"></p>",
                ResourceOrigin.APPLICATION,
                null));

        var report = new TemplateTypeValidator(types, List.of(component), List.of())
                .validate(List.of(template));

        assertEquals(List.of(), report.diagnostics());
        assertEquals(2, report.coverage().validExpressions());
    }
}
