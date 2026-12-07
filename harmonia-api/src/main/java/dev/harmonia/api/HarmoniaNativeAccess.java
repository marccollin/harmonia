package dev.harmonia.api;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/** Lists model types that need generated accessors for native-image rendering. */
@Retention(RetentionPolicy.SOURCE)
@Target(ElementType.TYPE)
public @interface HarmoniaNativeAccess {
    /** Model types for which access metadata should be generated. */
    Class<?>[] value();
}
