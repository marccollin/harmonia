# Maven integration

Harmonia works with both Gradle (see [gradle.md](gradle.md)) and Maven. Available since 0.2.

The `harmonia-maven-plugin` validates templates and generates the module registry after `compile`
(goal `harmonia:generate`, default phase `process-classes`). The annotation processor is configured
explicitly on `maven-compiler-plugin`; the plugin does not inject it. Use the same `moduleId` in
both places.

```xml
<dependencies>
  <dependency>
    <groupId>io.github.marccollin</groupId>
    <artifactId>harmonia-api</artifactId>
    <version>0.4.0</version>
  </dependency>
  <dependency>
    <groupId>io.github.marccollin</groupId>
    <artifactId>harmonia-core</artifactId>
    <version>0.4.0</version>
  </dependency>
</dependencies>

<build>
  <plugins>
    <plugin>
      <artifactId>maven-compiler-plugin</artifactId>
      <configuration>
        <annotationProcessorPaths>
          <path>
            <groupId>io.github.marccollin</groupId>
            <artifactId>harmonia-processor</artifactId>
            <version>0.4.0</version>
          </path>
        </annotationProcessorPaths>
        <compilerArgs>
          <arg>-Aharmonia.moduleId=com.acme:app</arg>
        </compilerArgs>
      </configuration>
    </plugin>
    <plugin>
      <groupId>io.github.marccollin</groupId>
      <artifactId>harmonia-maven-plugin</artifactId>
      <version>0.4.0</version>
      <configuration>
        <moduleId>com.acme:app</moduleId>
      </configuration>
      <executions>
        <execution>
          <goals><goal>generate</goal></goals>
        </execution>
      </executions>
    </plugin>
  </plugins>
</build>
```

The declaration registry name is derived from the module ID, so no other `-A` option is needed.

## Parameters of `harmonia:generate`

| Parameter | Property | Default |
| --- | --- | --- |
| `moduleId` | `harmonia.moduleId` | `${project.groupId}:${project.artifactId}` |
| `declarationRegistryName` | | derived from `moduleId` |
| `registryMajor` / `registryMinor` | `harmonia.registryMajor` / `harmonia.registryMinor` | `1` / `1` |
| `templateRoots` | | `src/main/resources` |
| `maxDynamicPercent` | `harmonia.maxDynamicPercent` | `100` (check disabled) |
| `generatedSourcesDirectory` | | `target/generated-sources/harmoniaRegistry/java` |
| `generatedResourcesDirectory` | | `target/generated-resources/harmoniaRegistry` |
| `release` | `maven.compiler.release` | `17` |
| `skip` | `harmonia.skip` | `false` |

## Frameworks

The Maven setup above is the same for every framework; add the framework adapter as a dependency.
The application must expose the generated registry as a bean, exactly as with Gradle: load it with
`ServiceLoader<ComponentRegistryProvider>` and publish it as a `ComponentRegistry` bean. Without it,
the framework adapter has no registry (Quarkus fails at build time).

| Framework | Dependency | Extra Maven configuration |
| --- | --- | --- |
| Spring Boot | `harmonia-spring-boot-starter` | none; `spring-boot-maven-plugin` keeps the generated service file in the jar |
| Micronaut | `harmonia-micronaut` | list `micronaut-inject-java` in `annotationProcessorPaths` together with `harmonia-processor` |
| Quarkus | `harmonia-quarkus-runtime` | none; `quarkus-maven-plugin:build` runs after `harmonia:generate` (`process-classes`) |

```java
@Bean // Spring; use @Singleton @Produces (Quarkus) or @Factory @Singleton (Micronaut)
ComponentRegistry generatedApplicationRegistry() {
    return ServiceLoader.load(ComponentRegistryProvider.class).findFirst().orElseThrow().registry();
}
```

## Differences from Gradle

The Maven plugin has no build cache and no incremental generation: the registry is regenerated on
each build. The Maven Wrapper (`./mvnw verify`) is provided at the repository root. Native-image
metadata checks are only exercised with Gradle for now; the JVM setups for Spring Boot, Micronaut and
Quarkus were verified with Maven.
