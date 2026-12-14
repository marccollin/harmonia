package dev.harmonia.gradle;

import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

public abstract class HarmoniaExtension {
    public abstract Property<String> getModuleId();

    public abstract Property<Integer> getRegistryMajor();

    public abstract Property<Integer> getRegistryMinor();

    public abstract ListProperty<String> getTemplateRoots();

    /** Maximum percentage (0-100) of expressions that may stay unverified; 100 disables the check. */
    public abstract Property<Integer> getMaxDynamicPercent();

    public HarmoniaExtension(ObjectFactory objects) {
        getMaxDynamicPercent().convention(100);
        getModuleId().convention("");
        getRegistryMajor().convention(1);
        getRegistryMinor().convention(1);
        getTemplateRoots().convention(java.util.List.of("src/main/resources"));
    }
}
