package dev.harmonia.core.parser.html;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.fail;

import dev.harmonia.core.ast.template.ElementNode;
import dev.harmonia.core.ast.template.Template;
import dev.harmonia.core.ast.template.TemplateNode;
import dev.harmonia.core.ast.template.TextNode;
import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import dev.harmonia.core.source.SourceSpan;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

/** Seeded random inputs: the parser may reject them, but only with a TemplateParseException. */
final class HtmlTemplateParserFuzzTest {
    private static final long SEED = 20261217L;
    private static final String[] FRAGMENTS = {
        "<", ">", "/", "=", "\"", "'", " ", "\n", "\r\n", "<!--", "-->", "<!", "<!doctype html>", "</", "/>", "<?",
        "<div>", "</div>", "<p", "<p a=\"b\">", "</p>", "<br>", "<br/>", "<img src=x>", "<comp:block>", "</comp:block>",
        "<comp:block comp:with=\"a=${x}, b='1,2'\">", "<script>", "</script>", "<textarea>", "</textarea>", "<title>",
        "</title>", "a", "text", "${x}", "${a < b}", "#{msg}", "é", "日本", "😀", "\t", "&amp;", "\0", "-", ":", "_",
        "a=b", "c='d'", "e=\"f\"", "<b>", "</b>", "<li comp:each=\"i : ${l}\">", "</li>"
    };

    private static Template parse(String source) {
        return new HtmlTemplateParser().parse(SourceResource.of("fuzz.html", source, ResourceOrigin.APPLICATION, null));
    }

    @Test
    void randomFragmentsNeverCrashTheParser() {
        Random random = new Random(SEED);
        int accepted = 0;
        for (int round = 0; round < 20_000; round++) {
            StringBuilder source = new StringBuilder();
            int length = random.nextInt(14);
            for (int index = 0; index < length; index++) {
                source.append(FRAGMENTS[random.nextInt(FRAGMENTS.length)]);
            }
            String text = source.toString();
            try {
                checkInvariants(text, parse(text));
                accepted++;
            } catch (TemplateParseException expected) {
                assertTrue(expected.span().endOffset() <= text.length(), "error span out of bounds for: " + text);
            } catch (RuntimeException | StackOverflowError unexpected) {
                fail("Unexpected " + unexpected + " for input: " + text.replace("\n", "\\n"), unexpected);
            }
        }
        assertTrue(accepted > 200, "the generator should produce some valid templates, got " + accepted);
    }

    @Test
    void randomCharactersNeverCrashTheParser() {
        Random random = new Random(SEED + 1);
        String alphabet = "<>/=\"'!-?abc :\n\r\t\u00e9\ud83d\ude00";
        for (int round = 0; round < 20_000; round++) {
            char[] characters = new char[random.nextInt(40)];
            for (int index = 0; index < characters.length; index++) {
                characters[index] = alphabet.charAt(random.nextInt(alphabet.length()));
            }
            String text = new String(characters);
            try {
                checkInvariants(text, parse(text));
            } catch (TemplateParseException expected) {
                assertTrue(expected.span().endOffset() <= text.length(), "error span out of bounds for: " + text);
            } catch (RuntimeException unexpected) {
                fail("Unexpected " + unexpected + " for input: " + text.replace("\n", "\\n"), unexpected);
            }
        }
    }

    @Test
    void everyPrefixOfAValidTemplateIsAcceptedOrRejectedCleanly() {
        String source = "<!doctype html>\n<html><head><title>t &amp; u</title><script>if (a<b) {}</script></head>"
                + "<body><!-- c --><comp:block comp:with=\"a=${x}\"><ul><li comp:each=\"i : ${l}\" title='v'>"
                + "${i}<br><img src=\"a.png\"></li></ul></comp:block></body></html>";
        parse(source);
        for (int end = 0; end < source.length(); end++) {
            String prefix = source.substring(0, end);
            try {
                checkInvariants(prefix, parse(prefix));
            } catch (TemplateParseException expected) {
                assertTrue(expected.span().endOffset() <= prefix.length(), prefix);
            }
        }
    }

    @Test
    void generatedTreesParseBackToTheSameStructure() {
        Random random = new Random(SEED + 2);
        String[] names = {"div", "p", "span", "comp:block", "comp:card", "ul", "li", "b"};
        for (int round = 0; round < 2_000; round++) {
            StringBuilder source = new StringBuilder();
            List<String> shape = new ArrayList<>();
            generate(random, names, source, shape, 0);
            Template template = parse(source.toString());
            List<String> parsed = new ArrayList<>();
            describe(template.nodes(), parsed);
            assertEquals(mergeText(shape), parsed, source.toString());
            checkInvariants(source.toString(), template);
        }
    }

    private static void generate(Random random, String[] names, StringBuilder source, List<String> shape, int depth) {
        int children = depth >= 6 ? 0 : random.nextInt(4);
        for (int index = 0; index < children; index++) {
            switch (random.nextInt(5)) {
                case 0 -> {
                    String text = "t" + random.nextInt(100);
                    source.append(text);
                    shape.add("text:" + text);
                }
                case 1 -> {
                    source.append("<br>");
                    shape.add("<br>");
                    shape.add("</>");
                }
                default -> {
                    String name = names[random.nextInt(names.length)];
                    source.append('<').append(name);
                    if (random.nextBoolean()) {
                        source.append(" comp:if=\"${a > b}\" x='y'");
                    }
                    source.append('>');
                    shape.add("<" + name + ">");
                    generate(random, names, source, shape, depth + 1);
                    source.append("</").append(name).append('>');
                    shape.add("</>");
                }
            }
        }
    }

    private static List<String> mergeText(List<String> shape) {
        List<String> merged = new ArrayList<>();
        for (String entry : shape) {
            int last = merged.size() - 1;
            if (last >= 0 && entry.startsWith("text:") && merged.get(last).startsWith("text:")) {
                merged.set(last, merged.get(last) + entry.substring(5));
            } else {
                merged.add(entry);
            }
        }
        return merged;
    }

    private static void describe(List<TemplateNode> nodes, List<String> out) {
        for (TemplateNode node : nodes) {
            if (node instanceof ElementNode element) {
                out.add("<" + element.name() + ">");
                describe(element.children(), out);
                out.add("</>");
            } else if (node instanceof TextNode text) {
                out.add("text:" + text.text());
            }
        }
    }

    /** Spans stay inside the source, children inside their parent, and siblings are ordered and disjoint. */
    private static void checkInvariants(String source, Template template) {
        checkNodes(source, template.nodes(), 0, source.length());
    }

    private static void checkNodes(String source, List<TemplateNode> nodes, int from, int to) {
        int previousEnd = from;
        for (TemplateNode node : nodes) {
            SourceSpan span = node.span();
            assertTrue(span.startOffset() >= previousEnd, "overlapping siblings in: " + source);
            assertTrue(span.endOffset() <= to, "span beyond its parent in: " + source);
            assertTrue(span.endOffset() <= source.length(), "span beyond the source in: " + source);
            previousEnd = span.endOffset();
            if (node instanceof TextNode text) {
                assertEquals(text.text(), source.substring(span.startOffset(), span.endOffset()));
            }
            if (node instanceof ElementNode element) {
                checkNodes(source, element.children(), span.startOffset(), span.endOffset());
            }
        }
    }
}
