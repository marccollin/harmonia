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

final class TemplateTypeValidatorMessageTest {
    @Test
    void validates_direct_and_wrapped_message_arguments_without_checking_keys() {
        StaticTypeRegistry types = StaticTypeRegistry.of(List.of(new StaticTypeContract(
                "example.Product",
                List.of(new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String")))));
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
        TemplateTypeValidator validator = new TemplateTypeValidator(types, List.of(component), List.of());

        var valid = validator.validate(List.of(template(
                "<p>#{catalog.summary(${product.name}, product.name)}</p>")));
        var invalid = validator.validate(List.of(template(
                "<p>#{catalog.summary(${product.missing})}</p>")));

        assertEquals(List.of(), valid.diagnostics());
        assertEquals(DiagnosticCode.UNKNOWN_MEMBER, invalid.diagnostics().get(0).code());
    }

    private static dev.harmonia.core.ast.template.Template template(String source) {
        return new HtmlTemplateParser().parse(SourceResource.of(
                "components/card.html", source, ResourceOrigin.APPLICATION, null));
    }
}
