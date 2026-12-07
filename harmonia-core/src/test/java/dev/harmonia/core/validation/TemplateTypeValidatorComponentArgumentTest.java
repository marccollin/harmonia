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

final class TemplateTypeValidatorComponentArgumentTest {
    @Test
    void validates_expression_and_literal_component_arguments() {
        StaticTypeRegistry types = StaticTypeRegistry.of(List.of(new StaticTypeContract(
                "example.Product",
                List.of(new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String")))));
        ComponentContract page = component(
                "page", "components/page.html", parameter("product", "example.Product"));
        ComponentContract card = component(
                "card",
                "components/card.html",
                parameter("product", "example.Product"),
                parameter("quantity", "int"),
                parameter("label", "java.lang.String"));
        TemplateTypeValidator validator = new TemplateTypeValidator(types, List.of(page, card), List.of());

        var valid = validator.validate(List.of(template(
                "<comp:card product=\"${product}\" quantity=\"2\" label=\"Featured\"></comp:card>")));
        var invalid = validator.validate(List.of(template(
                "<comp:card product=\"${product.name}\" quantity=\"wrong\" label=\"Featured\"></comp:card>")));

        assertEquals(List.of(), valid.diagnostics());
        assertEquals(
                List.of(DiagnosticCode.TYPE_MISMATCH, DiagnosticCode.TYPE_MISMATCH),
                invalid.diagnostics().stream().map(value -> value.code()).toList());
    }

    @Test
    void rejects_literals_that_do_not_fit_the_numeric_parameter_type() {
        ComponentContract page = component("page", "components/page.html");
        ComponentContract card = component(
                "card",
                "components/card.html",
                parameter("count", "int"),
                parameter("big", "java.math.BigInteger"),
                parameter("price", "java.math.BigDecimal"),
                parameter("ratio", "double"));
        TemplateTypeValidator validator =
                new TemplateTypeValidator(StaticTypeRegistry.of(List.of()), List.of(page, card), List.of());

        var valid = validator.validate(List.of(template(
                "<comp:card count=\"2\" big=\"12345678901234567890\" price=\"1.5\" ratio=\"1e3\"></comp:card>")));
        var invalid = validator.validate(List.of(template(
                "<comp:card count=\"1.5\" big=\"1.5\" price=\"1.5\" ratio=\"1.5\"></comp:card>")));
        var overflow = validator.validate(List.of(template(
                "<comp:card count=\"99999999999\" big=\"1\" price=\"1\" ratio=\"1\"></comp:card>")));

        assertEquals(List.of(), valid.diagnostics());
        assertEquals(2, invalid.diagnostics().size());
        assertEquals(1, overflow.diagnostics().size());
    }

    private static ComponentContract component(
            String name, String path, ParameterContract... parameters) {
        return new ComponentContract(
                name, "example." + name, path, "digest", List.of(parameters), List.of(), List.of());
    }

    private static ParameterContract parameter(String name, String type) {
        return new ParameterContract(
                name, type, true, ParameterContract.DefaultKind.NONE, Optional.empty(), Optional.empty());
    }

    private static dev.harmonia.core.ast.template.Template template(String source) {
        return new HtmlTemplateParser().parse(SourceResource.of(
                "components/page.html", source, ResourceOrigin.APPLICATION, null));
    }
}
