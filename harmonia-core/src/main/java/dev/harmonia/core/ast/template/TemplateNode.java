package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceSpan;

/** A source-located node in the parsed template tree. */
public interface TemplateNode {
    SourceSpan span();
}
