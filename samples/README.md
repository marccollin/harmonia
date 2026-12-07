# Running the Harmonia samples

The samples demonstrate server-side template rendering with Spring Boot, Quarkus, and Micronaut.
The component-store example also shows a reusable component library packaged as a separate module.
All examples use in-memory data; no database or external service is required.

Run the commands below from the repository root, not from the `samples` directory. Use the checked-in
Gradle wrapper so the framework versions and project dependencies match this checkout.

## Prerequisites

- A JDK capable of running the repository's Gradle wrapper, with `JAVA_HOME` pointing to it.
- A Java 17 toolchain available to Gradle; the sample compilation and application tasks use the
  repository's Java 17 toolchain configuration.
- Internet access for the first build to download Gradle and dependencies.
- A free HTTP port. The applications default to port `8080`, so run one at a time.

This checkout enables the optional Thim benchmark with `withThim=true` in `gradle.properties`,
which requires a JDK 27 or newer Gradle runtime. The sample commands explicitly pass
`-PwithThim=false` to avoid that unrelated requirement. You can also run Gradle with JDK 27 if
you want to keep the benchmark enabled.

The run tasks build their required project dependencies; publishing Harmonia artifacts locally is
not necessary. Leave the command running while using the application, and press `Ctrl+C` to stop it.

## Choose an example

| Module | Purpose | Launch task |
|---|---|---|
| `spring` | Basic Spring Boot dashboard and an order-list fragment. | `:samples:spring:run` |
| `quarkus` | The same dashboard through the Quarkus adapter. | `:samples:quarkus:run` or `:samples:quarkus:quarkusDev` |
| `micronaut` | The same dashboard through the Micronaut adapter. | `:samples:micronaut:run` |
| `spring-components` | Store dashboard, component fragments, and a template-syntax showcase. | `:samples:spring-components:run` |
| `spring-components-library` | Component declarations and templates consumed by the component-store application. | Library only; no server or run task. |

## Spring Boot dashboard

```shell
./gradlew -PwithThim=false :samples:spring:run
```

Open:

- <http://localhost:8080/> for the dashboard.
- <http://localhost:8080/dashboard/orders> for the order-list fragment.

The application declares its registry directly and renders templates from
`spring/src/main/resources/views`.

To use another port:

```shell
./gradlew -PwithThim=false :samples:spring:run --args='--server.port=8081'
```

## Quarkus dashboard

For a regular JVM launch, the `run` task builds the Quarkus package and starts its runner:

```shell
./gradlew -PwithThim=false :samples:quarkus:run
```

For development mode with live reload:

```shell
./gradlew -PwithThim=false :samples:quarkus:quarkusDev
```

Open <http://localhost:8080/> or <http://localhost:8080/dashboard/orders>.
Templates are in `quarkus/src/main/resources/views`.

For a packaged JVM application instead of development mode:

```shell
./gradlew -PwithThim=false :samples:quarkus:quarkusBuild
java -jar samples/quarkus/build/quarkus-app/quarkus-run.jar
```

Keep the whole `quarkus-app` directory when moving this application; the runner JAR depends on
the other files in that directory. To change the packaged application's port:

```shell
java -Dquarkus.http.port=8081 -jar samples/quarkus/build/quarkus-app/quarkus-run.jar
```

## Micronaut dashboard

The application launch task is:

```shell
./gradlew -PwithThim=false :samples:micronaut:run
```

The intended endpoints are <http://localhost:8080/> and
<http://localhost:8080/dashboard/orders>. Templates are in
`micronaut/src/main/resources/views`.

The build configures Micronaut annotation processing so the controller and registry factory are
available to dependency injection. To use another port:

```shell
MICRONAUT_SERVER_PORT=8081 ./gradlew -PwithThim=false :samples:micronaut:run
```

## Spring Boot component store

```shell
./gradlew -PwithThim=false :samples:spring-components:run
```

This builds `spring-components-library` as a dependency, including its generated accessors and
registries. The application obtains the library's generated registry through a
`ComponentRegistryProvider`; templates live in the library JAR rather than the application module.

The application exposes:

| URL | Content |
|---|---|
| <http://localhost:8080/> | Store dashboard composed from reusable components. |
| <http://localhost:8080/syntax> | Directive and expression showcase. |
| <http://localhost:8080/syntax?lang=en> | Showcase with English messages. |
| <http://localhost:8080/syntax?lang=fr> | Showcase with French messages. |
| <http://localhost:8080/orders/H-2048> | An individual order-row component fragment. |
| <http://localhost:8080/products/HM-101> | An individual product-card component fragment. |

The component library can be built and its generated registry checked independently:

```shell
./gradlew -PwithThim=false :samples:spring-components-library:check
```

## Troubleshooting and further reading

If Gradle reports the Thim JDK requirement, make sure `-PwithThim=false` is present or run Gradle
with JDK 27 or newer. If it cannot find the Java 17 toolchain, install or configure that toolchain
before starting an application.

If a server reports that port `8080` is occupied, stop the other application or select a different
port. Wait for server startup before opening the URLs; compilation completing is not enough.

Framework integration details are documented in the [Spring](../docs/spring.md),
[Quarkus](../docs/quarkus.md), and [Micronaut](../docs/micronaut.md) guides. For how declarations
become registries and render programs, see the [technical reference](../docs/technical-reference.md).
