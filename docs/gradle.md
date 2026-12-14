# Gradle integration

Apply the Harmonia plugin to an application or component module, configure its stable module ID and
template roots, and put `harmonia-processor` on the annotation-processor path. The lifecycle is:

```text
compileJava -> generated declarations/accessors
            -> generateHarmoniaRegistrySources
            -> compileHarmoniaRegistryJava -> classes/jar
```

The generation task is cacheable. Its relative template inputs, compiled declarations, dependency
registries, module ID, registry version, roots, strictness, and generator version determine output.
The generated application registry directly composes module registries in stable module-ID order.

Run `./gradlew check` for standard verification, `./gradlew docsTest` for executable documentation
snippets, and `./gradlew frameworkIntegrationTest` for the JVM adapter suites. Run
`./gradlew nativeAllTest` only with GraalVM Native Image installed (or `GRAALVM_HOME` set).

Published API/core runtime paths use only JDK classes. Dependency-policy verification rejects
external runtime modules there.

## Limiting unverified expressions

By default, expressions that cannot be statically verified (`Object` values, raw maps, ...) are only
counted in the build log. To fail the build when too many remain, set a maximum percentage:

```kotlin
harmonia {
    maxDynamicPercent.set(10)   // 0-100, default 100 (disabled)
}
```

The build fails with `DYNAMIC_COVERAGE_EXCEEDED` when the share of dynamic expressions exceeds it.
