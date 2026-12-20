package dev.harmonia.api.render;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.junit.jupiter.api.Test;

class RenderContextTest {
    @Test
    void strictContextsKeepAnOrderedCopyOfTheVariables() {
        Map<String, Object> variables = new LinkedHashMap<>();
        variables.put("b", 1);
        variables.put("a", null);
        RenderContext context = RenderContext.strict(variables);
        variables.put("c", 3);

        assertEquals(List.of("b", "a"), List.copyOf(context.variables().keySet()));
        assertNull(context.variables().get("a"));
        assertThrows(UnsupportedOperationException.class, () -> context.variables().put("d", 4));
        assertEquals(UnresolvedValuePolicy.THROW, context.unresolvedValuePolicy());
        assertEquals(Locale.ROOT, context.locale());
    }

    @Test
    void strictContextsRejectNullNames() {
        Map<String, Object> variables = new HashMap<>();
        variables.put(null, "value");

        NullPointerException failure =
                assertThrows(NullPointerException.class, () -> RenderContext.strict(variables));
        assertEquals("variable name", failure.getMessage());
        assertThrows(NullPointerException.class, () -> RenderContext.strict(null));
    }
}
