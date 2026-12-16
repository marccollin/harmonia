# Native image

Harmonia's native path is closed-world by design. The generated application registry directly
references every module registry and accessor; adapters register exact template resources. Runtime
does not scan, parse registry metadata, use `ServiceLoader`, or reflectively access domain data.

[Compiled templates](compiled-templates.md) follow the same rule: each generated renderer is instantiated
directly by the module registry and uses no reflection, so no extra native-image metadata is needed.

Annotate an otherwise unreachable application model with `@HarmoniaNativeAccess`. The processor
generates the same direct accessor used for a component parameter type:

```java
@HarmoniaNativeAccess({SearchResult.class})
final class HarmoniaAccessConfiguration {}

public final class SearchResult { /* eligible direct members */ }
```

Spring contributes `RuntimeHintsRegistrar` resource hints. Quarkus reads generated
`ComponentRegistryProvider` service descriptors from application archives during augmentation and
emits exact `NativeImageResourceBuildItem` values. Micronaut's build-time
`HarmoniaNativeResourceConfigurationGenerator` consumes those generated providers and writes exact
standard GraalVM resource metadata. Framework reflection registration is an explicit fallback only
for third-party types that cannot be directly accessed; it is not a silent Harmonia fallback.

With GraalVM Native Image available, run `./gradlew nativeSpringTest`, `nativeQuarkusTest`, and
`nativeMicronautTest` (or `nativeAllTest`). Each conformance job must render every template
reachable from the generated application registry.
