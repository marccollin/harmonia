package dev.harmonia.core.parser.expression;

import static org.junit.jupiter.api.Assertions.assertEquals;

import dev.harmonia.core.ast.expression.Expression;
import dev.harmonia.core.parser.message.MessageExpressionParser;
import dev.harmonia.core.source.SourceSpan;
import org.junit.jupiter.api.Test;

final class ExpressionSourceSpanTest {
    @Test
    void preserves_nested_property_call_and_index_token_spans() {
        SourceSpan container = new SourceSpan("views/page.html", 20, 53, 3, 5, 3, 38);
        Expression expression =
                new ExpressionParser().parse("${order.customer.items[0].format('x')}", container);
        Expression.Call call = (Expression.Call) expression;
        Expression.Property method = (Expression.Property) call.target();
        Expression.Index index = (Expression.Index) method.target();
        Expression.Property items = (Expression.Property) index.target();

        assertSpan(method.span(), 46, 52, 3, 31);
        assertSpan(items.span(), 37, 42, 3, 22);
        assertSpan(index.index().span(), 43, 44, 3, 28);
        assertSpan(call.arguments().get(0).span(), 53, 56, 3, 38);
    }

    @Test
    void preserves_message_argument_spans_for_wrapped_and_direct_expressions() {
        SourceSpan container = new SourceSpan("views/page.html", 100, 149, 7, 9, 7, 58);
        var message = new MessageExpressionParser().parse(
                "#{catalog.summary(${products.size()}, count)}", container);

        assertEquals(2, message.arguments().size());
        assertSpan(message.arguments().get(0).span(), 118, 136, 7, 27);
        assertSpan(message.arguments().get(1).span(), 138, 143, 7, 47);
    }

    private static void assertSpan(SourceSpan span, int start, int end, int line, int column) {
        assertEquals(start, span.startOffset());
        assertEquals(end, span.endOffset());
        assertEquals(line, span.startLine());
        assertEquals(column, span.startColumn());
    }
}
