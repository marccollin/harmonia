# Quarkus

Add the Harmonia Quarkus runtime and deployment artifacts. Produce the generated application
registry directly:

```java
@Produces @Singleton
ComponentRegistry generatedApplicationRegistry() {
  return GeneratedApplicationRegistry.INSTANCE;
}
```

The deployment processor validates registry resources, records direct registry initialization,
registers exact templates with `NativeImageResourceBuildItem`, and watches templates for dev-mode
reload. The runtime bean and fragment renderer use the same core engine and registry as other
adapters. No runtime registry discovery or metadata parser is used.

Typed full views use the shared `@TemplateEntryPoint(template = "...")` model annotation. The
annotation processor and Gradle plugin validate those roots before Quarkus augmentation; the
adapter does not inspect JAX-RS resources and does not alter static expression validation diagnostics or coverage.
