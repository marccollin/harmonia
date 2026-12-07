package dev.harmonia.core.source;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.time.Instant;
import java.util.Arrays;
import java.util.HexFormat;
import java.util.Objects;
import java.util.Optional;

/** Template source with its normalized path, content digest, origin, and optional modification time. */
public record SourceResource(
        String logicalPath,
        String content,
        String sha256,
        ResourceOrigin origin,
        Optional<Instant> lastModified) {

    public SourceResource {
        logicalPath = normalizePath(logicalPath);
        Objects.requireNonNull(content, "content");
        Objects.requireNonNull(sha256, "sha256");
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(lastModified, "lastModified");
        if (!sha256.matches("[0-9a-f]{64}")) {
            throw new IllegalArgumentException("sha256 must be 64 lowercase hexadecimal characters");
        }
    }

    /** Creates a resource and computes its SHA-256 digest from the UTF-8 content. */
    public static SourceResource of(
            String logicalPath,
            String content,
            ResourceOrigin origin,
            Instant lastModified) {
        return new SourceResource(
                logicalPath,
                content,
                digest(content),
                origin,
                Optional.ofNullable(lastModified));
    }

    private static String normalizePath(String path) {
        Objects.requireNonNull(path, "logicalPath");
        String normalized = path.replace('\\', '/');
        while (normalized.startsWith("/")) {
            normalized = normalized.substring(1);
        }
        if (normalized.isBlank() || Arrays.asList(normalized.split("/")).contains("..")) {
            throw new IllegalArgumentException("logicalPath must be a safe classpath-relative path");
        }
        return normalized;
    }

    private static String digest(String content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256")
                    .digest(content.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(digest);
        } catch (NoSuchAlgorithmException exception) {
            throw new IllegalStateException("SHA-256 is required by the Java platform", exception);
        }
    }
}
