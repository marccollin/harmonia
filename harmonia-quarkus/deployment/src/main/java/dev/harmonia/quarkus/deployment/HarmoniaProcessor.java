package dev.harmonia.quarkus.deployment;

import dev.harmonia.api.registry.ComponentRegistryProvider;
import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.render.TemplateEngine;
import dev.harmonia.quarkus.runtime.HarmoniaRecorder;
import io.quarkus.arc.deployment.SyntheticBeanBuildItem;
import io.quarkus.arc.deployment.UnremovableBeanBuildItem;
import io.quarkus.deployment.annotations.BuildProducer;
import io.quarkus.deployment.annotations.BuildStep;
import io.quarkus.deployment.annotations.ExecutionTime;
import io.quarkus.deployment.annotations.Record;
import io.quarkus.deployment.builditem.ApplicationArchivesBuildItem;
import io.quarkus.deployment.builditem.CombinedIndexBuildItem;
import io.quarkus.deployment.builditem.FeatureBuildItem;
import io.quarkus.deployment.builditem.HotDeploymentWatchedFileBuildItem;
import io.quarkus.deployment.builditem.nativeimage.RuntimeInitializedClassBuildItem;
import io.quarkus.deployment.builditem.nativeimage.NativeImageResourceBuildItem;
import jakarta.inject.Singleton;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import org.jboss.jandex.DotName;

public final class HarmoniaProcessor {
    private static final String FEATURE = "harmonia";
    private static final String PROVIDER_SERVICE =
            "META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider";

    @BuildStep
    FeatureBuildItem feature() {
        return new FeatureBuildItem(FEATURE);
    }

    @BuildStep
    RuntimeInitializedClassBuildItem initializeDirectRegistryAtRuntime() {
        return new RuntimeInitializedClassBuildItem("dev.harmonia.quarkus.runtime.HarmoniaRuntimeProducer");
    }

    @BuildStep
    UnremovableBeanBuildItem retainGeneratedApplicationRegistry() {
        return UnremovableBeanBuildItem.beanTypes(ComponentRegistry.class);
    }

    @BuildStep
    HarmoniaTemplateResourcesBuildItem generatedTemplateResources(
            ApplicationArchivesBuildItem applicationArchives, CombinedIndexBuildItem combinedIndex) {
        List<String> providers = new ArrayList<>();
        for (var archive : applicationArchives.getAllApplicationArchives()) {
            Path descriptor = archive.getChildPath(PROVIDER_SERVICE);
            if (descriptor != null && Files.isRegularFile(descriptor)) {
                try (var lines = Files.lines(descriptor)) {
                    lines.map(String::trim)
                            .filter(line -> !line.isEmpty() && !line.startsWith("#"))
                            .forEach(providers::add);
                } catch (IOException exception) {
                    throw new IllegalStateException("Unable to read generated Harmonia registry provider descriptor "
                            + descriptor, exception);
                }
            }
        }
        combinedIndex.getIndex()
                .getAllKnownImplementations(DotName.createSimple(ComponentRegistryProvider.class.getName()))
                .forEach(provider -> providers.add(provider.name().toString()));
        return generatedTemplateResources(providers, Thread.currentThread().getContextClassLoader());
    }

    HarmoniaTemplateResourcesBuildItem generatedTemplateResources(ClassLoader classLoader) {
        List<String> providers = java.util.ServiceLoader.load(ComponentRegistryProvider.class, classLoader)
                .stream()
                .map(provider -> provider.type().getName())
                .toList();
        return generatedTemplateResources(providers, classLoader);
    }

    HarmoniaTemplateResourcesBuildItem generatedTemplateResources(List<String> providerClasses, ClassLoader classLoader) {
        TreeSet<String> resources = new TreeSet<>();
        for (String providerClass : providerClasses.stream().distinct().toList()) {
            try {
                Class<?> type = Class.forName(providerClass, true, classLoader);
                if (!ComponentRegistryProvider.class.isAssignableFrom(type)) {
                    throw new IllegalStateException("Generated Harmonia registry provider " + providerClass
                            + " does not implement " + ComponentRegistryProvider.class.getName());
                }
                ComponentRegistryProvider provider = (ComponentRegistryProvider) type.getDeclaredConstructor().newInstance();
                resources.addAll(provider.registry().templateResources());
            } catch (ReflectiveOperationException exception) {
                throw new IllegalStateException(
                        "Unable to instantiate generated Harmonia registry provider " + providerClass, exception);
            }
        }
        return new HarmoniaTemplateResourcesBuildItem(java.util.List.copyOf(resources));
    }

    @BuildStep
    @Record(ExecutionTime.RUNTIME_INIT)
    SyntheticBeanBuildItem templateEngine(HarmoniaRecorder recorder) {
        return SyntheticBeanBuildItem.configure(TemplateEngine.class)
                .scope(Singleton.class)
                .supplier(recorder.templateEngineSupplier())
                .setRuntimeInit()
                .done();
    }

    @BuildStep
    void registerRegistryResources(
            HarmoniaTemplateResourcesBuildItem templates,
            BuildProducer<NativeImageResourceBuildItem> nativeResources,
            BuildProducer<HotDeploymentWatchedFileBuildItem> watchedFiles) {
        for (String template : templates.resources()) {
            nativeResources.produce(new NativeImageResourceBuildItem(template));
            watchedFiles.produce(new HotDeploymentWatchedFileBuildItem(template));
        }
    }
}
