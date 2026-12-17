package dev.harmonia.core.parser;

import java.util.ArrayList;
import java.util.List;

/** Splits the value of a {@code comp:with} into bindings at the commas outside strings and brackets. */
public final class WithBindingSplitter {
    private WithBindingSplitter() {
    }

    /** The {@code [start, end)} range of each binding in {@code text}. */
    public static List<int[]> ranges(String text) {
        List<int[]> result = new ArrayList<>();
        int start = 0;
        int depth = 0;
        char quote = 0;
        boolean escaped = false;
        for (int index = 0; index < text.length(); index++) {
            char character = text.charAt(index);
            if (quote != 0) {
                if (escaped) escaped = false;
                else if (character == '\\') escaped = true;
                else if (character == quote) quote = 0;
            } else if (character == '\'' || character == '"') {
                quote = character;
            } else if (character == '(' || character == '[' || character == '{') {
                depth++;
            } else if (character == ')' || character == ']' || character == '}') {
                depth = Math.max(0, depth - 1);
            } else if (character == ',' && depth == 0) {
                result.add(new int[] {start, index});
                start = index + 1;
            }
        }
        result.add(new int[] {start, text.length()});
        return result;
    }
}
