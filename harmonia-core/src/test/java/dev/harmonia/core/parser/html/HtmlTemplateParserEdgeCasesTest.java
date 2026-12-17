package dev.harmonia.core.parser.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.harmonia.core.ast.template.CommentNode;
import dev.harmonia.core.ast.template.DoctypeNode;
import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.ast.template.TextNode;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.util.List;
import org.junit.jupiter.api.Test;

final class HtmlTemplateParserEdgeCasesTest {
    private static Template parse(String source) {
        return new HtmlTemplateParser()
                .parse(SourceResource.of("edge.html", source, ResourceOrigin.APPLICATION, null));
    }

    private static ElementNode element(TemplateNode node) {
        return assertInstanceOf(ElementNode.class, node);
    }

    private static void rejects(String source) {
        assertThrows(TemplateParseException.class, () -> parse(source), source);
    }

    @Test
    void emptyAndWhitespaceOnlyInput() {
        assertTrue(parse("").nodes().isEmpty());
        List<TemplateNode> nodes = parse(" \n\t ").nodes();
        assertEquals(1, nodes.size());
        assertEquals(" \n\t ", assertInstanceOf(TextNode.class, nodes.get(0)).text());
    }

    @Test
    void attributeForms() {
        ElementNode input = element(parse("<input a b=c d='x\"y' e=\"x'y\" f = \"spaced\">").nodes().get(0));
        assertEquals(List.of("a", "b", "d", "e", "f"),
                input.attributes().stream().map(attribute -> attribute.name()).toList());
        assertEquals("", input.attributes().get(0).value());
        assertEquals(0, input.attributes().get(0).quote());
        assertEquals("c", input.attributes().get(1).value());
        assertEquals("x\"y", input.attributes().get(2).value());
        assertEquals('\'', input.attributes().get(2).quote());
        assertEquals("x'y", input.attributes().get(3).value());
        assertEquals("spaced", input.attributes().get(4).value());
    }

    @Test
    void anUnquotedValueCannotStartWithTheTagEnd() {
        rejects("<p a=>x</p>");
    }

    @Test
    void quotedAttributeValuesMayContainMarkupCharacters() {
        ElementNode div = element(parse("<div title=\"a > b < c\" data-x='</div>'>t</div>").nodes().get(0));
        assertEquals("a > b < c", div.attributes().get(0).value());
        assertEquals("</div>", div.attributes().get(1).value());
        assertEquals(1, div.children().size());
    }

    @Test
    void attributeValueSpansPointAtTheValueOnly() {
        String source = "<p title=\"hello\"></p>";
        var value = element(parse(source).nodes().get(0)).attributes().get(0).valueSpan();
        assertEquals("hello", source.substring(value.startOffset(), value.endOffset()));
    }

    @Test
    void voidElementsNeedNoClosingTag() {
        List<TemplateNode> nodes = parse("<br><img src=a><hr/><input>").nodes();
        assertEquals(4, nodes.size());
        nodes.forEach(node -> {
            assertTrue(element(node).voidElement());
            assertTrue(element(node).children().isEmpty());
        });
        rejects("<br></br>");
    }

    @Test
    void voidAndCaseInsensitiveNames() {
        assertTrue(element(parse("<BR>").nodes().get(0)).voidElement());
        ElementNode div = element(parse("<DIV>x</div>").nodes().get(0));
        assertEquals("DIV", div.name());
        assertEquals(1, element(parse("<div>x</DIV >").nodes().get(0)).children().size());
    }

    @Test
    void selfClosingNonVoidElementsAreRejected() {
        rejects("<div/>");
        rejects("<comp:block />");
        rejects("<span x=\"1\"/>");
    }

    @Test
    void rawTextElementsKeepTheirContentAsText() {
        for (String name : List.of("script", "style", "textarea", "title")) {
            String body = "<div> a < b </p><!-- not a comment -->";
            ElementNode raw = element(parse("<" + name + ">" + body + "</" + name + ">").nodes().get(0));
            assertEquals(1, raw.children().size(), name);
            assertEquals(body, assertInstanceOf(TextNode.class, raw.children().get(0)).text(), name);
        }
    }

    @Test
    void rawTextClosingTagIsCaseInsensitiveAndRequiresBoundary() {
        ElementNode script = element(parse("<script>a</scripts>b</SCRIPT >").nodes().get(0));
        assertEquals("a</scripts>b", assertInstanceOf(TextNode.class, script.children().get(0)).text());
    }

    @Test
    void emptyRawTextElementHasNoChild() {
        assertTrue(element(parse("<script></script>").nodes().get(0)).children().isEmpty());
    }

    @Test
    void unclosedRawTextIsRejected() {
        rejects("<script>var a = 1;");
        rejects("<textarea></textareas>");
    }

    @Test
    void commentsAndDoctype() {
        List<TemplateNode> nodes = parse("<!DOCTYPE html><!----><!-- a -- b < c > --><!doctype x>").nodes();
        assertEquals(4, nodes.size());
        assertInstanceOf(DoctypeNode.class, nodes.get(0));
        assertEquals("<!---->", assertInstanceOf(CommentNode.class, nodes.get(1)).text());
        assertEquals("<!-- a -- b < c > -->", assertInstanceOf(CommentNode.class, nodes.get(2)).text());
        assertInstanceOf(DoctypeNode.class, nodes.get(3));
    }

    @Test
    void unsupportedAndTruncatedMarkupIsRejected() {
        for (String source : List.of(
                "<!-- open", "<!doctype", "<![CDATA[x]]>", "<?xml version=\"1.0\"?>",
                "<p", "<p a", "<p a=", "<p a=\"x", "<p a='x", "<p a=>", "</", "</p", "</>", "</ p q>", "<p =x>",
                "<p \"x\">", "<p>", "</p>", "<p></q>", "<p><b></p></b>", "<a><b></a>")) {
            rejects(source);
        }
    }

    @Test
    void errorsPointAtTheOffendingLine() {
        TemplateParseException error = assertThrows(TemplateParseException.class, () -> parse("<p>\n  ok\n</p>\n</div>"));
        assertEquals(4, error.span().startLine());
        TemplateParseException unclosed = assertThrows(TemplateParseException.class, () -> parse("<div>\n<p>\n"));
        assertEquals(2, unclosed.span().startLine());
        TemplateParseException mismatch = assertThrows(TemplateParseException.class, () -> parse("<div>\n<p>\n</div>"));
        assertEquals(3, mismatch.span().startLine());
    }

    @Test
    void lineAndColumnTrackingAcrossLineEndings() {
        List<TemplateNode> nodes = parse("<a>\r\n<b></b>\n\t<c></c></a>").nodes();
        List<TemplateNode> children = element(nodes.get(0)).children();
        ElementNode c = element(children.get(children.size() - 1));
        assertEquals(3, c.span().startLine());
        assertEquals(2, c.span().startColumn());
        assertEquals(2, element(children.get(1)).span().startLine());
    }

    @Test
    void unicodeNamesAndTextAreKept() {
        ElementNode element = element(parse("<comp:été data-café=\"ü\">日本語 😀</comp:été>").nodes().get(0));
        assertEquals("comp:été", element.name());
        assertEquals("ü", element.attributes().get(0).value());
        assertEquals("日本語 😀", assertInstanceOf(TextNode.class, element.children().get(0)).text());
    }

    @Test
    void harmoniaDirectivesAreOrdinaryAttributes() {
        ElementNode li = element(parse("<li comp:each=\"o : ${orders}\" comp:if=\"${o.ok}\" comp:text='${o.n}'></li>")
                .nodes().get(0));
        assertEquals(3, li.attributes().size());
        assertEquals("${o.n}", li.attributes().get(2).value());
    }

    private static String textOf(String source) {
        ElementNode p = element(parse(source).nodes().get(0));
        assertEquals(1, p.children().size(), source);
        return assertInstanceOf(TextNode.class, p.children().get(0)).text();
    }

    @Test
    void aLessThanThatCannotOpenMarkupIsText() {
        assertEquals("a < b", textOf("<p>a < b</p>"));
        assertEquals("a <= b", textOf("<p>a <= b</p>"));
        assertEquals("1<2", textOf("<p>1<2</p>"));
        assertEquals("<>", textOf("<p><></p>"));
        assertEquals("x <", assertInstanceOf(TextNode.class, parse("x <").nodes().get(0)).text());
        assertEquals("<", assertInstanceOf(TextNode.class, parse("<").nodes().get(0)).text());
    }

    @Test
    void expressionsMayContainLessThanInText() {
        assertEquals("${a < b}", textOf("<p>${a < b}</p>"));
        assertEquals("${a<b}", textOf("<p>${a<b}</p>"));
        assertEquals("${a <b && c<d}", textOf("<p>${a <b && c<d}</p>"));
        assertEquals("#{k(a<b)}", textOf("<p>#{k(a<b)}</p>"));
        assertEquals("x ${a<b} y ${c<d} z", textOf("<p>x ${a<b} y ${c<d} z</p>"));
    }

    @Test
    void expressionScanningUnderstandsBracesAndStrings() {
        assertEquals("${m({'k': 1}) < '}<b>'}", textOf("<p>${m({'k': 1}) < '}<b>'}</p>"));
        assertEquals("${\"a\\\"<b\"}", textOf("<p>${\"a\\\"<b\"}</p>"));
    }

    @Test
    void markupAroundAnExpressionIsStillMarkup() {
        ElementNode p = element(parse("<p>${a<b}<b>x</b>${c<d}</p>").nodes().get(0));
        assertEquals(3, p.children().size());
        assertEquals("${a<b}", assertInstanceOf(TextNode.class, p.children().get(0)).text());
        assertEquals("b", element(p.children().get(1)).name());
        assertEquals("${c<d}", assertInstanceOf(TextNode.class, p.children().get(2)).text());
    }

    @Test
    void anUnclosedExpressionFallsBackToPlainScanning() {
        assertEquals("${a < b", textOf("<p>${a < b</p>"));
        rejects("<p>${a<b</p>");
        rejects("<p>${</p><b>");
    }

    @Test
    void nestedElementsKeepTheirStructure() {
        ElementNode root = element(parse(
                "<comp:block comp:with=\"a=1\"><comp:block comp:each=\"i : ${l}\"><ul><li><b>x</b><br>y</li></ul>"
                        + "</comp:block><!-- c --></comp:block>").nodes().get(0));
        assertEquals(2, root.children().size());
        ElementNode inner = element(root.children().get(0));
        ElementNode li = element(element(inner.children().get(0)).children().get(0));
        assertEquals(List.of("b", "br"), li.children().stream()
                .filter(ElementNode.class::isInstance).map(node -> element(node).name()).toList());
        assertInstanceOf(CommentNode.class, root.children().get(1));
    }

    @Test
    void elementSpanCoversStartAndEndTags() {
        String source = "x <p>a<b>c</b></p> y";
        ElementNode p = element(parse(source).nodes().get(1));
        assertEquals("<p>a<b>c</b></p>", source.substring(p.span().startOffset(), p.span().endOffset()));
        ElementNode b = element(p.children().get(1));
        assertEquals("<b>c</b>", source.substring(b.span().startOffset(), b.span().endOffset()));
    }

    @Test
    void veryDeepNestingParses() {
        int depth = 1500;
        String source = "<div>".repeat(depth) + "x" + "</div>".repeat(depth);
        TemplateNode node = parse(source).nodes().get(0);
        int levels = 0;
        while (node instanceof ElementNode element) {
            levels++;
            node = element.children().get(0);
        }
        assertEquals(depth, levels);
        assertFalse(node instanceof ElementNode);
    }

    @Test
    void manySiblingsKeepTheirOrder() {
        StringBuilder source = new StringBuilder();
        for (int index = 0; index < 500; index++) {
            source.append("<i>").append(index).append("</i>");
        }
        List<TemplateNode> nodes = parse(source.toString()).nodes();
        assertEquals(500, nodes.size());
        assertEquals("499", assertInstanceOf(TextNode.class, element(nodes.get(499)).children().get(0)).text());
    }
}
