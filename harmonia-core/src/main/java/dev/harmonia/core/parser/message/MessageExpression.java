package dev.harmonia.core.parser.message;

import dev.harmonia.core.source.SourceSpan;
import java.util.List;

/** Parsed message key and its source-located expression arguments. */
public record MessageExpression(String key, List<Argument> arguments) {
    public MessageExpression {
        arguments = List.copyOf(arguments);
    }

    public record Argument(String source, SourceSpan span) {
    }
}
