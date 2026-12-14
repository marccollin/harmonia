package dev.harmonia.core.validation;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.api.registry.ComponentContract;
import dev.harmonia.api.registry.ParameterContract;
import dev.harmonia.api.registry.SlotContract;
import dev.harmonia.core.diagnostic.DiagnosticCode;
import dev.harmonia.core.parser.html.HtmlTemplateParser;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;

class TemplateValidatorTest {
    private static final ComponentContract CARD = new ComponentContract(
            "card",
            "example.Card",
            "components/card.html",
            "digest",
            List.of(new ParameterContract(
                    "title", "java.lang.String", true, ParameterContract.DefaultKind.NONE, Optional.empty(), Optional.empty())),
            List.of(new SlotContract("body", true, false)),
            List.of());

    @Test
    void requiresForwardedSlotsFeedingRequiredSlotsToBeRequired() {
        String forwardOptional = "<comp:card title=\"t\"><comp:fill slot=\"body\"><comp:slot name=\"body\"></comp:slot></comp:fill></comp:card>";
        String forwardRequired = "<comp:card title=\"t\"><comp:fill slot=\"body\"><comp:slot name=\"body\" required=\"true\"></comp:slot></comp:fill></comp:card>";
        String withFallback = "<comp:card title=\"t\"><comp:fill slot=\"body\"><comp:slot name=\"body\">x</comp:slot></comp:fill></comp:card>";

        var optional = diagnostics(forwardOptional);
        assertEquals(List.of(DiagnosticCode.MISSING_SLOT), optional.stream().map(d -> d.code()).toList());
        assertEquals("body", optional.get(0).subjectName().orElseThrow());
        assertTrue(diagnostics(forwardRequired).isEmpty());
        assertTrue(diagnostics(withFallback).isEmpty());
    }

    private static List<dev.harmonia.core.diagnostic.ValidationDiagnostic> diagnostics(String markup) {
        var template = new HtmlTemplateParser().parse(
                SourceResource.of("pages/forward.html", markup, ResourceOrigin.APPLICATION, null));
        return new TemplateValidator().validate(List.of(template), List.of(CARD));
    }

    @Test
    void reportsEveryContractViolationWithPreciseSubjects() {
        var template = new HtmlTemplateParser().parse(SourceResource.of(
                "pages/broken.html",
                "<comp:card extra=\"x\"><comp:fill slot=\"missing\">x</comp:fill></comp:card>",
                ResourceOrigin.APPLICATION,
                null));

        var diagnostics = new TemplateValidator().validate(List.of(template), List.of(CARD));

        assertEquals(
                List.of(DiagnosticCode.UNKNOWN_PARAMETER, DiagnosticCode.MISSING_PARAMETER,
                        DiagnosticCode.UNKNOWN_SLOT, DiagnosticCode.MISSING_SLOT),
                diagnostics.stream().map(diagnostic -> diagnostic.code()).toList());
        assertTrue(diagnostics.stream().allMatch(diagnostic ->
                diagnostic.span().resourcePath().equals("pages/broken.html")
                        && diagnostic.span().startLine() == 1));
        assertEquals("extra", diagnostics.get(0).subjectName().orElseThrow());
    }
}
