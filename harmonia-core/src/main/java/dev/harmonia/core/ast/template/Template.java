package dev.harmonia.core.ast.template;

import dev.harmonia.core.source.SourceResource;
import java.util.List;
import java.util.Objects;

/** Parsed template resource and its top-level nodes. */
public record Template(SourceResource resource, List<TemplateNode> nodes) {
    public Template {
        Objects.requireNonNull(resource, "resource");
        nodes = List.copyOf(nodes);
    }
}
