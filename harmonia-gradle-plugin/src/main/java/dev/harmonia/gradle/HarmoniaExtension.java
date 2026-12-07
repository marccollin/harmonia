package dev.harmonia.gradle;

import org.gradle.api.model.ObjectFactory;
import org.gradle.api.provider.ListProperty;
import org.gradle.api.provider.Property;

public abstract class HarmoniaExtension {
    public abstract Property<String> getModuleId();

    public abstract Property<Integer> getRegistryMajor();

    public abstract Property<Integer> getRegistryMinor();

    public abstract ListProperty<String> getTemplateRoots();

    public HarmoniaExtension(ObjectFactory objects) {
        getModuleId().convention("");
        getRegistryMajor().convention(1);
        getRegistryMinor().convention(1);
        getTemplateRoots().convention(java.util.List.of("src/main/resources"));
    }
}
