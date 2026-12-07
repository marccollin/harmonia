package dev.harmonia.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Exposes a method for invocation from a template expression. */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.METHOD)
public @interface TemplateCallable {
    /** Template-visible method name; defaults to the Java method name. */
    String value() default "";
}
