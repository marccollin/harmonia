# Harmonia

[![Maven Central](https://img.shields.io/maven-central/v/io.github.marccollin/harmonia-core)](https://central.sonatype.com/artifact/io.github.marccollin/harmonia-core)

**Component-based HTML templates for Java, with build-time type checking and familiar
Thymeleaf-style syntax.**

Harmonia combines HTML templates with typed Java component contracts. Compose pages from reusable
components, pass named parameters and customize content through slots. The build checks component
calls and expressions against the available model types before those templates reach production.

The runtime is framework-neutral, with adapters for Spring Boot, Quarkus and Micronaut. Render a
full page or an individual component through the same engine. More testing has been performed for Spring Boot.

## Why Harmonia?

- **Components as a first-class concept.** Give a component a name, typed parameters and a template.
  Use slots to compose layouts and package reusable components in separate libraries.
- **Type safety at build time.** Check known model properties, method calls, indexes, operators,
  component arguments and required parameters and slots. Errors include template source locations.
- **HTML-first templates.** Keep ordinary HTML and add `comp:text`, `comp:if`, `comp:each` and
  `${...}` expressions rather than mixing Java statements into markup.
- **Pages and fragments.** Render components independently for partial updates, including
  HTMX-style interactions, without maintaining a second template.
- **Direct model access.** Generated accessors read domain models without reflective property
  lookup. API and core have no external runtime dependencies.

## A component model inspired by Angular and React

Harmonia takes its component vocabulary from the way Angular and React encourage developers to
build interfaces: small, reusable pieces with explicit inputs, composed into larger views.
An Angular component's inputs or a React component's props have a counterpart in Harmonia's typed
parameters. Angular content projection and React's children/composition patterns have a counterpart
in Harmonia's slots and fills. These are design influences, not API compatibility.

The important idea is a **component boundary**, not just a reusable fragment of markup. A component
declares what data it accepts and where callers may supply content. Its callers do not need to
know its internal HTML and its template can evolve without duplicating that markup across pages.
Harmonia makes those boundaries visible to the build through Java contracts.

Java frameworks such as Tapestry and Wicket also made components central to web development, but
Harmonia does not adopt their application-level component machinery. Wicket organizes interfaces
around server-side Java component objects and their hierarchy; Tapestry provides managed pages and
components with framework lifecycle and event handling. Harmonia stays narrower: a component is a
rendering contract and an HTML template, not a framework-managed UI object.

That distinction shapes how an application uses Harmonia:

- Controllers and application services own request handling, business logic and state.
- Templates compose components by supplying parameters and content, without creating a Java UI
  object tree or wiring component event handlers.
- The same component can produce markup inside a full page or as an independently rendered
  fragment for an HTMX-style update.

Harmonia borrows the compositional approach of Angular and React while keeping rendering on the
server. It does not introduce a virtual DOM, client-side component lifecycle, hydration, or
automatic reactive updates. Browser behavior remains ordinary HTML and whatever JavaScript the
application chooses to add.

## Components, parameters and slots

Declare the component contract in Java:

```java
import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "content-panel", template = "components/content-panel.html")
public record ContentPanel(@Parameter String title) {
}
```

Define its template in `src/main/resources/components/content-panel.html`:

```html
<section class="panel">
  <h2 comp:text="${title}">Panel title</h2>
  <div class="panel-body">
    <comp:slot name="default">
      <p>No content supplied.</p>
    </comp:slot>
  </div>
  <footer>
    <comp:slot name="actions">
      <span>No actions available.</span>
    </comp:slot>
  </footer>
</section>
```

Then compose it in another template:

```html
<comp:content-panel title="Account">
  <p>Your account details go here.</p>
  <comp:fill slot="actions">
    <a href="/account/edit">Edit account</a>
  </comp:fill>
</comp:content-panel>
```

Ordinary children fill the declared `default` slot. Named fills replace their slot's fallback
content. The build rejects unknown components, parameters and slots, missing required inputs,
and component-call cycles.

A Java component type describes a contract; Harmonia does not instantiate it to render the
component. See the [component guide](docs/components.md) for defaults, required slots and isolated
rendering.

## Type-safe templates

Component templates get their root types from `@Parameter` declarations. If a parameter is a
`Product`, the build can check `${product.name}` against the members exposed by that model and
reject a typo such as `${product.name2}`.

Full pages can declare their root schema with `@TemplateEntryPoint`:

```java
import dev.harmonia.api.TemplateEntryPoint;
import java.util.List;

@TemplateEntryPoint(template = "views/catalog.html")
public record CatalogView(List<Product> products) {
    public record Product(String name, boolean available) {
    }
}
```

```html
<ul>
  <li comp:each="product : ${products}" comp:if="${product.available}">
    <span comp:text="${product.name}">Product name</span>
  </li>
</ul>
```

Validation understands the collection element type, the iteration scope and the model properties.
The annotation supplies build-time metadata; the application still supplies values in the render
context.

Type checking is explicit about its limits: expressions with insufficient static information,
such as `Object` values or raw maps, are reported as **dynamic**, not silently treated as proven
safe. Dynamic models and untyped pages remain supported. See the
[validation guide](docs/validation.md) for coverage reporting and diagnostics.

## Familiar to Thymeleaf users

Harmonia uses attribute-based directives and delimited expressions:

| Intent | Harmonia syntax |
|---|---|
| Escaped text | `comp:text="${name}"` |
| Conditional element | `comp:if="${enabled}"` / `comp:unless="${enabled}"` |
| Iteration | `comp:each="item,state : ${items}"` |
| Dynamic attribute | `comp:attr-title="${title}"` |
| Conditional CSS class | `comp:class-active="${active}"` |
| Localized message | `comp:text="#{welcome}"` |
| Reusable composition | `<comp:content-panel>...</comp:content-panel>` |

The syntax is familiar, but Harmonia is **not Thymeleaf-template compatible**. It has its own
expression grammar and component model, not Thymeleaf dialects or Spring EL. Templates must be
migrated and checked, not just switched to a different engine.

Text and attribute values are escaped for their output context. `comp:utext` deliberately writes
unescaped markup and must only receive trusted or application-sanitized content. See the
[template reference](docs/reference.md), [security guide](docs/security.md) and
[Thymeleaf migration guide](docs/thymeleaf-migration.md).

## Installation

Harmonia is published on [Maven Central](https://central.sonatype.com/namespace/io.github.marccollin)
under the `io.github.marccollin` group. Import the BOM to keep all modules aligned, then add the
adapter for your framework (`harmonia-spring-boot-starter`, `harmonia-quarkus-runtime` or
`harmonia-micronaut`), the annotation processor and the Gradle plugin:

```kotlin
plugins {
    java
    id("io.github.marccollin.harmonia") version "0.5.0"
}

dependencies {
    implementation(platform("io.github.marccollin:harmonia-bom:0.5.0"))
    annotationProcessor(platform("io.github.marccollin:harmonia-bom:0.5.0"))
    implementation("io.github.marccollin:harmonia-api")
    implementation("io.github.marccollin:harmonia-spring-boot-starter")
    annotationProcessor("io.github.marccollin:harmonia-processor")
}
```

`moduleId` defaults to `group:name` and `templateRoots` to `src/main/resources`; override them in a
`harmonia { }` block only when needed. For a step-by-step setup, see
[Getting started](docs/getting-started.md).

The same artifacts are available with Maven:

```xml
<dependencyManagement>
  <dependencies>
    <dependency>
      <groupId>io.github.marccollin</groupId>
      <artifactId>harmonia-bom</artifactId>
      <version>0.5.0</version>
      <type>pom</type>
      <scope>import</scope>
    </dependency>
  </dependencies>
</dependencyManagement>
```

The API may change before 1.0.0. See the [Gradle guide](docs/gradle.md) or the [Maven guide](docs/maven.md) (0.2+) for the full setup.

## Try it

To explore the samples, clone the repository and, from its root, start the Spring Boot component-store sample:

```shell
./gradlew -PwithThim=false :samples:spring-components:run
```

Open <http://localhost:8080/> for the store, or <http://localhost:8080/syntax> for the syntax
showcase. The sample uses a separate component-library module with generated contracts and
accessors.

Other framework samples:

```shell
./gradlew -PwithThim=false :samples:quarkus:run
./gradlew -PwithThim=false :samples:micronaut:run
```

Run one application at a time; all default to port `8080`. The build uses a Java 17 toolchain.
Choose a JDK supported by the Gradle wrapper for `JAVA_HOME`. The optional Thim benchmark is
disabled by default (`withThim=false` in `gradle.properties`); enable it with `-PwithThim=true`,
which requires a JDK 27 or newer Gradle runtime.
See [samples/README.md](samples/README.md) for prerequisites, endpoints and port configuration.

## How it works

The annotation processor discovers component declarations and model members, generating direct
accessors and build-only metadata. The Gradle plugin parses templates, validates their structure
and known types and generates module and application registries.

At runtime, core loads the registered HTML resources and prepares reusable render programs when
the engine is constructed. Each render evaluates the current model and writes to an `Appendable`.
In compiled mode (the default since 0.5.0) the build also generates one Java renderer per template,
which the engine uses instead of the interpreter, with identical output; a template that cannot be
compiled falls back to the interpreter. See [Compiled templates](docs/compiled-templates.md).
Rendering is synchronous rather than a native reactive pipeline.

For Gradle configuration, start with the [Gradle guide](docs/gradle.md) and the
[component-library sample](samples/spring-components-library/build.gradle.kts). Framework wiring is
covered in the [Spring Boot](docs/spring.md), [Quarkus](docs/quarkus.md) and
[Micronaut](docs/micronaut.md) guides.

## Documentation and development

| Guide | Topics |
|---|---|
| [Getting started](docs/getting-started.md) | From an empty Spring Boot project to a rendered component. |
| [Technical reference](docs/technical-reference.md) | End-to-end build and rendering lifecycle. |
| [Core](harmonia-core/README.md) | Parsing, validation, execution and contributor guidance. |
| [Processor](harmonia-processor/README.md) | Annotation processing and generated accessors and metadata. |
| [Testkit](harmonia-testkit/README.md) | Shared fixtures and assertion helpers. |
| [Native image](docs/native-image.md) | Generated access and resource registration. |
| [Fragment caching](docs/caching.md) | Cache identity and isolation requirements. |
| [Compiled templates](docs/compiled-templates.md) | Build-time generated renderers, how to switch between compiled and interpreted mode, and performance. |
| [Benchmarks](benchmarks/spring-boot/README.md) | Workload, methodology and performance comparisons. |

Run the executable documentation examples and compile the basic framework samples:

```shell
./gradlew -PwithThim=false docsTest
```

Framework adapter regression suites are available through:

```shell
./gradlew -PwithThim=false frameworkIntegrationTest
```
