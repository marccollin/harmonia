# Micronaut

Add `harmonia-micronaut`. The Harmonia build plugin generates the application registry and exposes
it as a `ComponentRegistryProvider` service; supply it as a bean from a factory:

```java
@Factory
final class RegistryFactory {
  @Bean @Singleton ComponentRegistry generatedApplicationRegistry() {
    return ServiceLoader.load(ComponentRegistryProvider.class)
        .findFirst()
        .orElseThrow(() -> new IllegalStateException("No Harmonia registry on the classpath"))
        .registry();
  }
}
```

The integration supplies compile-time engine/view/fragment beans, exact resource metadata, and
development restart invalidation. During native packaging,
`HarmoniaNativeResourceConfigurationGenerator` reads generated
`ComponentRegistryProvider` services and writes the exact standard GraalVM resource configuration;
it is application-agnostic and does not inspect runtime metadata. `@ReflectionConfig` is limited to
adapter internals or an explicit application fallback; ordinary component parameter models use
generated direct accessors.

Wire the generator into an application's native build with its main runtime classpath and an
application-owned output path:

```kotlin
val generateHarmoniaNativeMetadata = tasks.register<JavaExec>("generateHarmoniaNativeMetadata") {
  dependsOn("classes")
  classpath = sourceSets.named("main").get().runtimeClasspath
  mainClass = "dev.harmonia.micronaut.aot.HarmoniaNativeResourceConfigurationGenerator"
  args(layout.buildDirectory.file(
    "generated/resources/harmonia/META-INF/native-image/dev.harmonia/application/resource-config.json"
  ).get().asFile.absolutePath)
}
tasks.named("nativeCompile") { dependsOn(generateHarmoniaNativeMetadata) }
```

### Development mode

With `harmonia.development=true`, an edited template shows on the next request without a restart.
The engine works as described in [Spring development mode](spring.md#development-mode);
`harmonia.development-sources` lists source directories, such as `src/main/resources`, to read
before the class path.

Typed full views use the framework-neutral `@TemplateEntryPoint(template = "...")` annotation on a
public record or class. Micronaut consumes the generated static metadata directly; it does not scan
controllers or use reflection to infer model variables. Diagnostics and dynamic coverage therefore
match Spring and Quarkus.
