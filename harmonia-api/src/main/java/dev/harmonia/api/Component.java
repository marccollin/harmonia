package dev.harmonia.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Marks a type as a template component for build-time registry generation. */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface Component {
    /** Name used to invoke the component from a template. */
    String name();

    /** Template rendered for this component. */
    String template();
}
