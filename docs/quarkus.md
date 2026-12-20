# Quarkus

Add the Harmonia Quarkus runtime and deployment artifacts. The Harmonia build plugin generates the
application registry and exposes it as a `ComponentRegistryProvider` service; publish it as a
`ComponentRegistry` bean:

```java
@Produces @Singleton
ComponentRegistry generatedApplicationRegistry() {
  return ServiceLoader.load(ComponentRegistryProvider.class)
      .findFirst()
      .orElseThrow(() -> new IllegalStateException("No Harmonia registry on the classpath"))
      .registry();
}
```

The deployment processor validates registry resources, records direct registry initialization,
registers exact templates with `NativeImageResourceBuildItem`, and watches templates for dev-mode
reload. The runtime bean and fragment renderer use the same core engine and registry as other
adapters. No runtime registry discovery or metadata parser is used.

### Development mode

With `harmonia.development=true`, an edited template shows on the next request. The engine works as
described in [Spring development mode](spring.md#development-mode); `harmonia.development-sources`
lists source directories, such as `src/main/resources`, to read before the class path.

Typed full views use the shared `@TemplateEntryPoint(template = "...")` model annotation. The
annotation processor and Gradle plugin validate those roots before Quarkus augmentation; the
adapter does not inspect JAX-RS resources and does not alter static expression validation diagnostics or coverage.
