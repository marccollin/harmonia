package dev.harmonia.gradle.discovery;

import dev.harmonia.core.source.ResourceOrigin;
import dev.harmonia.core.source.SourceResource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

/** Discovers HTML sources by logical, root-relative path rather than machine paths. */
public final class TemplateDiscovery {
    public List<SourceResource> discover(List<Path> roots) throws IOException {
        List<SourceResource> result = new ArrayList<>();
        for (Path root : roots) {
            if (!Files.isDirectory(root)) {
                continue;
            }
            try (var paths = Files.walk(root)) {
                for (Path path : paths.filter(Files::isRegularFile)
                        .filter(candidate -> candidate.getFileName().toString().endsWith(".html"))
                        .sorted()
                        .toList()) {
                    String logicalPath = root.relativize(path).toString().replace(path.getFileSystem().getSeparator(), "/");
                    result.add(SourceResource.of(
                            logicalPath, Files.readString(path, StandardCharsets.UTF_8), ResourceOrigin.APPLICATION, null));
                }
            }
        }
        return result.stream()
                .sorted(Comparator.comparing(SourceResource::logicalPath))
                .toList();
    }
}
