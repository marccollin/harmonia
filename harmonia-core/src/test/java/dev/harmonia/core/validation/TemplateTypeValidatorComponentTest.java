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

final class TemplateTypeValidatorComponentTest {
    @Test
    void derives_complete_component_roots_from_parameter_contracts() {
        var product = new StaticTypeContract(
                "example.Product",
                List.of(new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String")));
        ComponentContract component = new ComponentContract(
                "card",
                "example.Card",
                "components/card.html",
                "digest",
                List.of(new ParameterContract(
                        "product",
                        "example.Product",
                        true,
                        ParameterContract.DefaultKind.NONE,
                        Optional.empty(),
                        Optional.empty())),
                List.of(),
                List.of());
        var valid = template("components/card.html", "<h1 comp:text=\"${product.name}\"></h1>");
        var invalid = template("components/card.html", "<h1 comp:text=\"${product.name2}\"></h1>");

        assertEquals(
                0,
                new TemplateTypeValidator(StaticTypeRegistry.of(List.of(product)), List.of(component), List.of())
                        .validate(List.of(valid)).diagnostics().size());
        assertEquals(
                DiagnosticCode.UNKNOWN_MEMBER,
                new TemplateTypeValidator(StaticTypeRegistry.of(List.of(product)), List.of(component), List.of())
                        .validate(List.of(invalid)).diagnostics().get(0).code());
    }

    private static dev.harmonia.core.ast.template.Template template(String path, String source) {
        return new HtmlTemplateParser().parse(SourceResource.of(path, source, ResourceOrigin.APPLICATION, null));
    }
}
