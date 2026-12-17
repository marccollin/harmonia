package dev.harmonia.core.parser;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.List;
import org.junit.jupiter.api.Test;

class WithBindingSplitterTest {
    @Test
    void ignoresCommasInsideCallsIndexesAndStrings() {
        String text = "a=${max(x, y)}, b=${list[1, 2]}, c=${'p,q'}, d=${\"it\\\",s\"}";
        List<String> parts = WithBindingSplitter.ranges(text).stream()
                .map(range -> text.substring(range[0], range[1]).trim())
                .toList();
        assertEquals(List.of("a=${max(x, y)}", "b=${list[1, 2]}", "c=${'p,q'}", "d=${\"it\\\",s\"}"), parts);
    }
}
