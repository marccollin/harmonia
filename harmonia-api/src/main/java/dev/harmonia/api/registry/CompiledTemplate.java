package dev.harmonia.api.registry;

/** Build-time generated renderer for one template resource. */
public interface CompiledTemplate {
    /** Logical path of the template resource this renderer was generated from. */
    String templatePath();

    /** SHA-256 of the source the renderer was generated from; a renderer is only used when it matches. */
    String sourceDigest();
}
