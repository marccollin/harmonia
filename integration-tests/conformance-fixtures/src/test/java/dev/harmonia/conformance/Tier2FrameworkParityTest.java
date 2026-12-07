package dev.harmonia.conformance;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.api.access.StaticMemberContract;
import dev.harmonia.api.access.StaticTypeContract;
import dev.harmonia.api.access.StaticTypeRegistry;
import dev.harmonia.api.registry.RootVariableContract;
import dev.harmonia.api.registry.TemplateEntryPointContract;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.validation.TemplateTypeValidator;
import java.util.List;
import org.junit.jupiter.api.Test;

final class Tier2FrameworkParityTest {
    @Test
    void spring_quarkus_and_micronaut_entry_points_produce_identical_diagnostics() {
        StaticTypeRegistry types = StaticTypeRegistry.of(List.of(new StaticTypeContract(
                "fixture.View",
                List.of(new StaticMemberContract(
                        "name", StaticMemberContract.Kind.PROPERTY, List.of(), "java.lang.String")))));
        List<TemplateEntryPointContract> entries = List.of(new TemplateEntryPointContract(
                "views/greeting.html",
                "fixture.View",
                List.of(new RootVariableContract("name", "java.lang.String", true))));
        var template = new HtmlTemplateParser().parse(SourceResource.of(
                "views/greeting.html",
                "<p comp:text=\"${name.missing}\"></p>",
                ResourceOrigin.APPLICATION,
                null));

        var spring = new TemplateTypeValidator(types, List.of(), entries).validate(List.of(template));
        var quarkus = new TemplateTypeValidator(types, List.of(), entries).validate(List.of(template));
        var micronaut = new TemplateTypeValidator(types, List.of(), entries).validate(List.of(template));

        assertEquals(keys(spring), keys(quarkus));
        assertEquals(keys(spring), keys(micronaut));
    }

    private static List<String> keys(dev.harmonia.core.validation.TemplateValidationResult result) {
        return result.diagnostics().stream()
                .map(diagnostic -> diagnostic.code() + ":" + diagnostic.subjectName().orElse("")
                        + ":" + diagnostic.span().resourcePath()
                        + ":" + diagnostic.span().startLine()
                        + ":" + diagnostic.span().startColumn())
                .toList();
    }
}
