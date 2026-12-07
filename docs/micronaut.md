# Micronaut

Add `harmonia-micronaut` and supply the generated registry from a factory:

```java
@Factory
final class RegistryFactory {
  @Bean @Singleton ComponentRegistry generatedApplicationRegistry() {
    return GeneratedApplicationRegistry.INSTANCE;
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

Typed full views use the framework-neutral `@TemplateEntryPoint(template = "...")` annotation on a
public record or class. Micronaut consumes the generated static metadata directly; it does not scan
controllers or use reflection to infer model variables. Diagnostics and dynamic coverage therefore
match Spring and Quarkus.
