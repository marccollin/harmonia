package dev.harmonia.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Declares a component parameter and its validation or default-value contract. */
@Retention(RetentionPolicy.SOURCE)
@Target({
    ElementType.FIELD,
    ElementType.METHOD,
    ElementType.PARAMETER,
    ElementType.RECORD_COMPONENT
})
public @interface Parameter {
    /** Template-visible parameter name; defaults to the annotated member's name. */
    String name() default "";

    /** Whether callers must supply this parameter when it has no default. */
    boolean required() default true;

    /** Whether {@link #defaultValue()} represents an explicit default value. */
    boolean hasDefault() default false;

    /** Literal default value used when {@link #hasDefault()} is true. */
    String defaultValue() default "";
}
