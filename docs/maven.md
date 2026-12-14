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
    <version>0.2.0</version>
  </dependency>
  <dependency>
    <groupId>io.github.marccollin</groupId>
    <artifactId>harmonia-core</artifactId>
    <version>0.2.0</version>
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
            <version>0.2.0</version>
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
      <version>0.2.0</version>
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
| `generatedSourcesDirectory` | | `target/generated-sources/harmoniaRegistry/java` |
| `generatedResourcesDirectory` | | `target/generated-resources/harmoniaRegistry` |
| `release` | `maven.compiler.release` | `17` |
| `skip` | `harmonia.skip` | `false` |

## Differences from Gradle

The Maven plugin has no build cache and no incremental generation: the registry is regenerated on
each build. The Maven Wrapper (`./mvnw verify`) is provided at the repository root. Spring Boot,
Quarkus and Micronaut modules, native-image metadata checks and publication are Gradle-only for now.
