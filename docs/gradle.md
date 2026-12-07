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
