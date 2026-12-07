package dev.harmonia.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares a model type and template pair for build-time template validation. */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface TemplateEntryPoint {
    /** Registered template validated against this type's model. */
    String template();
}
