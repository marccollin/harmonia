# Harmonia technical reference

This document follows a real component template from Java declarations and HTML source, through
Gradle validation and generated registries, to rendering. It focuses on the principal classes and
their handoffs. For user-facing syntax, see the [template reference](reference.md); for complete
language rules, see the [grammar contract](../specs/001-component-template-engine/contracts/grammar.md).

For core module responsibilities, validation stages, rendering internals, and contributor guidance,
see the [core developer guide](../harmonia-core/README.md).

## Example used in this walkthrough

The sample library declares [`ContentPanel`](../samples/spring-components-library/src/main/java/dev/harmonia/samples/components/ContentPanel.java):

```java
@Component(name = "content-panel", template = "components/content-panel.html")
public record ContentPanel(
        @Parameter String title,
        @Parameter(required = false, hasDefault = true, defaultValue = "") String eyebrow) {
}
```

Its [`components/content-panel.html`](../samples/spring-components-library/src/main/resources/components/content-panel.html)
uses both parameters and declares two slots:

```html
<section class="content-panel">
  <header>
    <span comp:if="${eyebrow != ''}" comp:text="${eyebrow}">Category</span>
    <h2 comp:text="${title}">Title</h2>
    <comp:slot name="actions">
      <span>No actions</span>
    </comp:slot>
  </header>
  <div class="panel-content">
    <comp:slot name="default">
      <p>No content available.</p>
    </comp:slot>
  </div>
</section>
```

A page can call it as shown in the [syntax sample](../samples/spring-components-library/src/main/resources/views/syntax.html):

```html
<comp:content-panel title="Components and slots" eyebrow="Composition">
  <comp:fill slot="actions">
    <comp:status-badge label="Edit" tone="info"></comp:status-badge>
  </comp:fill>
  <p>Caller-provided panel body.</p>
</comp:content-panel>
```

`ContentPanel` is a declaration for compile-time processing. Harmonia does not construct an
instance of that record to render the component. At runtime, the generated component contract
identifies the component template, its parameters, defaults, and slots.

## Lifecycle at a glance

The build pipeline generates and checks contracts; the runtime loads declared resources, prepares
render programs, and executes those programs against a render context.

```mermaid
flowchart TB
  subgraph build["Build: Gradle tasks"]
    java["Java sources + annotations"]
    processor["HarmoniaProcessor"]
    access["Generated direct model accessors<br/>+ declaration registry"]
    templates["TemplateDiscovery<br/>+ HtmlTemplateParser"]
    structureValidation["TemplateValidator<br/>+ ComponentCycleDetector"]
    expressionValidation["TemplateTypeValidator"]
    contracts["RegistrySourceGenerator"]
    output["Compiled module/application registries<br/>+ provider service file<br/>+ native resource metadata"]
    java --> processor --> access
    html["HTML template roots"] --> templates
    access --> structureValidation
    templates --> structureValidation --> expressionValidation --> contracts --> output
  end

  subgraph runtime["Runtime: application"]
    provider["ComponentRegistryProvider"]
    loader["RegistryTemplateLoader"]
    engine["HarmoniaTemplateEngine"]
    programs["RenderProgramCompiler<br/>AST to RenderProgram"]
    request["Framework adapter or caller<br/>RenderContext + template name"]
    exec["RenderProgramExecutor"]
    component["ComponentRenderer"]
    accessors["Generated ModelAccessorRegistry"]
    response["Appendable / HTTP response"]
    output --> provider --> loader --> engine --> programs
    programs --> exec
    request --> exec
    exec --> component
    exec --> accessors
    component --> exec
    exec --> response
  end
```

Build-time parsing and validation and runtime preparation are separate operations. Build-time checks
fail the Gradle task for known contract or type errors. At runtime, the core engine parses each
loaded template into an AST and lowers it to a `RenderProgram`; it does not read the processor's
build-only declaration registry.

## Build-time processing

The sample library uses the Gradle plugin and points `templateRoots` at
`src/main/resources`. The plugin wires `compileJava`, registry generation, generated-registry
compilation, and `classes`; `harmoniaValidateTemplates` exposes validation as a task as well.
Relevant configuration is in [`HarmoniaPlugin`](../harmonia-gradle-plugin/src/main/java/dev/harmonia/gradle/HarmoniaPlugin.java).

### 1. Java compilation discovers declarations and creates accessors

During `compileJava`, the plugin configures `HarmoniaProcessor` as the annotation processor.
[`HarmoniaProcessor`](../harmonia-processor/src/main/java/dev/harmonia/processor/HarmoniaProcessor.java)
collects:

- `@Component` types, their template paths, and their `@Parameter` declarations;
- `@TemplateEntryPoint` models and root variables for full-view type checking;
- explicitly listed `@HarmoniaNativeAccess` types.

For processor responsibilities, generated source details, and annotation rules, see the
[processor developer guide](../harmonia-processor/README.md).

For `ContentPanel`, this produces component metadata equivalent to the name `content-panel`, the
template path `components/content-panel.html`, and two parameter declarations: required
`String title` and optional `String eyebrow` with the literal default `""`.

`discoverModelTypes` follows component parameter and entry-point property types into model types,
including nested collection and array element types. [`AccessorModelBuilder`](../harmonia-processor/src/main/java/dev/harmonia/processor/access/AccessorModelBuilder.java)
selects eligible properties, callable methods, and indexes. [`AccessorGenerator`](../harmonia-processor/src/main/java/dev/harmonia/processor/access/AccessorGenerator.java)
then emits a Java `ModelAccessor` implementation with direct typed calls for those members. These
generated calls avoid reflective model access at runtime.

[`AccessorRegistryGenerator`](../harmonia-processor/src/main/java/dev/harmonia/processor/access/AccessorRegistryGenerator.java)
emits a registry mapping exact model `Class<?>` objects to those generated accessors.
[`DeclarationRegistryGenerator`](../harmonia-processor/src/main/java/dev/harmonia/processor/registry/DeclarationRegistryGenerator.java)
emits a separate build-only Java class containing component declarations, static member signatures,
entry-point roots, and the accessor registry's class name. For each property it also records the Java
member that reads it (`number()`, `isActive()`, a public field), so that generated renderers can call it
directly when the property's static type is known. This intermediate class is input to
Gradle validation; it is not the registry the application uses to render.

### 2. Gradle discovers template and dependency inputs

[`GenerateHarmoniaRegistrySources`](../harmonia-gradle-plugin/src/main/java/dev/harmonia/gradle/registry/GenerateHarmoniaRegistrySources.java)
is the cacheable registry-generation task. It submits
[`RegistryDiscoveryWorkAction`](../harmonia-gradle-plugin/src/main/java/dev/harmonia/gradle/registry/RegistryDiscoveryWorkAction.java)
in an isolated classloader. That action reads the current module's build-only declarations and
discovers dependency `ComponentRegistryProvider`s from the compile/runtime classpath. Its one
binary snapshot transfers declarations, dependency contracts, type contracts, and entry points
back to the task.

The action uses reflective loading and `ServiceLoader` only in this isolated build-discovery step.
Generated application code and normal runtime model access do not depend on this discovery
mechanism.

[`TemplateDiscovery`](../harmonia-gradle-plugin/src/main/java/dev/harmonia/gradle/discovery/TemplateDiscovery.java)
walks each configured root, reads `.html` files as UTF-8, and records root-relative logical paths.
[`SourceResource`](../harmonia-core/src/main/java/dev/harmonia/core/source/SourceResource.java)
normalizes those paths and calculates a SHA-256 content digest. Logical paths make contracts and
generated output independent of the machine-specific absolute source directory.

### 3. HTML becomes a source-located AST

[`HtmlTemplateParser`](../harmonia-core/src/main/java/dev/harmonia/core/parser/html/HtmlTemplateParser.java)
uses `HtmlTokenizer` to form a `Template` from text, comments, doctypes, and nested
`ElementNode`s. Nodes retain `SourceSpan`s so later diagnostics can identify a resource and line
and column. The parser enforces matched tags and explicit closing tags for Harmonia elements.

This AST is a shared structural representation. The validators inspect it; the runtime compiler
later lowers it to executable instructions.

### 4. Template structure validation checks structure and component contracts

The task derives a `ComponentContract` for each declared component. For `ContentPanel`, the
contract combines the annotation-derived parameter declarations with facts parsed from the
component template:

- `TemplateValidator.slots` extracts `actions` and `default`, including whether each slot has
  fallback content and whether it is required.
- The contract records the resource digest and any nested component dependencies.

`TemplateValidator` runs [`DirectiveNormalizer`](../harmonia-core/src/main/java/dev/harmonia/core/ast/normalize/DirectiveNormalizer.java)
and checks component calls against all current and dependency contracts. It catches unknown
components, unknown or missing required parameters, invalid or duplicate fills, and unknown or
missing required slots. [`ComponentCycleDetector`](../harmonia-core/src/main/java/dev/harmonia/core/validation/ComponentCycleDetector.java)
checks the component dependency graph for cycles.

For the example call, template structure validation sees the `content-panel` contract, accepts `title` and `eyebrow`,
checks that `actions` is declared, and treats the ordinary `<p>` as implicit content for the
declared `default` slot. Supplying both an explicit `default` fill and ordinary child content is an
error.

### 5. Static expression validation checks expressions against type contracts

The task merges static types and entry points from the module and its dependencies, then invokes
[`TemplateTypeValidator`](../harmonia-core/src/main/java/dev/harmonia/core/validation/TemplateTypeValidator.java).
For a component template, it constructs a complete root scope from the component's parameter
contracts. Thus `eyebrow` and `title` are known `String` variables in `content-panel.html`.
For a full view, `@TemplateEntryPoint` provides its root names and types. A template with neither
contract still participates in template structure validation, but expressions whose root types cannot be established may
be classified as dynamic rather than rejected.

`TemplateTypeValidator` parses expression syntax and delegates expression type rules to
[`ExpressionTypeValidator`](../harmonia-core/src/main/java/dev/harmonia/core/validation/ExpressionTypeValidator.java),
using `TypeSystem` and `CallableResolver` to resolve members and calls. For example,
`${title}` is valid, but `${title.unknownMember}` is an `UNKNOWN_MEMBER` error because the `String`
contract is known. An unknown root in a complete scope is `UNKNOWN_VARIABLE`. Operations that
cannot be proved because a type is dynamic remain dynamic. The task reports coverage and fails on
static expression validation error diagnostics.

### 6. Java registries are generated and compiled

After validation succeeds, [`RegistrySourceGenerator`](../harmonia-gradle-plugin/src/main/java/dev/harmonia/gradle/registry/RegistrySourceGenerator.java)
emits deterministic Java classes:

- A **module registry** contains this module's `ComponentContract`s, template paths, digests,
  parameter and slot contracts, static types, entry points, and a direct reference to its generated
  accessor registry.
- An **application registry** calls `ComponentRegistries.compose(...)` with the module registry
  and dependency registries. Composition checks registry-version compatibility, duplicate names,
  and conflicting type or entry-point contracts.
- A **provider** implements `ComponentRegistryProvider` and returns the application registry.

The task also writes the service-provider file under
`META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider`, listing the generated
provider class. It writes exact native-image resource metadata for the registry's template
resources. Finally, `compileHarmoniaRegistryJava` compiles these generated sources separately and
adds the classes and service resources to the main output.

At this point there are generated Java contracts and direct accessors. In compiled mode, the build
also generates one Java renderer class per template (see [Compiled templates](compiled-templates.md)).
The HTML stays available at runtime as registered resources, and the core engine prepares its
interpreted render programs from it when its resources are loaded. These programs are the fallback
when a template has no valid generated renderer.

## Runtime rendering

### 1. The framework obtains the generated application registry

The generated provider is the bridge between packaged output and runtime. In the sample application,
[`ComponentStoreSample`](../samples/spring-components/src/main/java/dev/harmonia/samples/components/ComponentStoreSample.java)
uses `ServiceLoader` to create a `ComponentRegistry` bean. Spring's
[`HarmoniaAutoConfiguration`](../harmonia-spring-boot-starter/src/main/java/dev/harmonia/spring/HarmoniaAutoConfiguration.java)
uses that bean to configure `HarmoniaTemplateEngine`.

Framework adapters have different bootstrapping details, but they supply the same core inputs:
registered resources and a generated `ComponentRegistry`.
[`RegistryTemplateLoader`](../harmonia-core/src/main/java/dev/harmonia/core/RegistryTemplateLoader.java)
loads only the paths returned by `registry.templateResources()` from the classpath. An undeclared
or missing resource is not silently substituted.

### 2. The engine prepares programs once per engine instance

The [`HarmoniaTemplateEngine`](../harmonia-core/src/main/java/dev/harmonia/core/HarmoniaTemplateEngine.java)
constructor parses each `SourceResource` with `HtmlTemplateParser`, then calls
[`RenderProgramCompiler`](../harmonia-core/src/main/java/dev/harmonia/core/render/program/RenderProgramCompiler.java).
The compiler applies `DirectiveNormalizer` and
[`ComponentNormalizer`](../harmonia-core/src/main/java/dev/harmonia/core/ast/normalize/ComponentNormalizer.java),
prepares interpolated expression parses, and lowers nodes to immutable `RenderInstruction`s held by
a `RenderProgram`. It does not render values at this stage.

`HarmoniaTemplateEngine` creates one `ExpressionParser` and shares it with the compiler and
`RenderProgramExecutor`. The parser caches parsed expressions by source and span. The executor's
`prepare` method also builds a lookup map for each element's `comp:*` directives. This work is
reused on subsequent renders of the same engine instance.

The engine constructs a [`ComponentRenderer`](../harmonia-core/src/main/java/dev/harmonia/core/render/ComponentRenderer.java)
from the generated registry and the same map of render programs. It indexes contracts by component
name and connects the renderer to `RenderProgramExecutor` for nested calls.

### 3. A framework supplies variables and calls the engine

The public `TemplateEngine` API accepts a template path, `RenderContext`, and output target.
`RenderContext` is an immutable holder for variables, locale, unresolved-value policy, diagnostics,
and message resolution. `RenderContext.strict(...)` selects the `THROW` policy for unresolved
expressions.

In the sample Spring application, the controller calls `engine.renderTemplate("views/syntax.html",
context)`. With Spring MVC view resolution, `HarmoniaViewResolver` instead creates a view whose
`render` method copies the Spring model into a strict context and calls the same engine. Both paths
converge on `HarmoniaTemplateEngine.renderTemplate`.

### 4. The executor walks instructions and evaluates directives

`HarmoniaTemplateEngine.renderTemplate` finds the prebuilt `RenderProgram` and invokes
`RenderProgramExecutor.execute`. The executor makes a `RenderFrame` from context variables.
`RenderFrame` maintains nested scopes for loop variables, `comp:with` locals, and component
parameters. A loop layer holds the current item and its position; the loop state object
(`index`, `count`, `first`, ...) is only built when an expression reads it.

For each instruction, `RenderProgramExecutor` writes literal text/comments/doctypes, or handles an
element. On ordinary elements it applies structural behavior in order: `comp:each`, `comp:with`,
`comp:if`/`comp:unless`, then output and child processing. `comp:text` is escaped with
`Escapers.text`; `comp:utext` is deliberately unescaped; `comp:attr-*` values use attribute
escaping, and URL values are checked by `Escapers.url`.

Expressions are evaluated against the current frame by
[`ExpressionEvaluator`](../harmonia-core/src/main/java/dev/harmonia/core/expression/ExpressionEvaluator.java).
Variables come from the frame; map properties and built-in indexes use direct map/list/array/string
operations. Model properties and methods resolve a generated `ModelAccessor`.

The accessor API is defined by [`ModelAccessor`](../harmonia-api/src/main/java/dev/harmonia/api/access/ModelAccessor.java)
and `ModelAccessorRegistry`. `ExpressionEvaluator` caches accessor lookup by the runtime model
class, then uses `AccessMember` IDs to call the generated `read`, `invoke`, or `index` method. There
is no reflective fallback for domain model access. An unresolved result follows the context policy:
throw, emit a diagnostic and empty output, return empty output, or preserve the original expression.

### 5. A component call switches template and establishes component inputs

When the executor sees `<comp:content-panel>`, it delegates the compiled element to
`ComponentRenderer.renderCall`:

1. It looks up the component contract by the tag suffix, `content-panel`.
2. It resolves the contract's template path to the prebuilt `RenderProgram` for
   `components/content-panel.html`.
3. It evaluates the call's non-`comp:*` attributes in the caller's `RenderFrame`. Literal values
   such as `"Composition"` remain strings; delimited values are evaluated.
4. It applies the parameter contract. Missing literal-default parameters receive their converted
   default; missing required parameters and unknown parameter names raise `RenderingException`.
5. It collects explicit `comp:fill` children by slot name. Ordinary children become the `default`
   slot when one is declared; otherwise they are exposed as implicit `children`.
6. It executes the component program with the same `RenderContext`, the evaluated component
   parameters, and the collected slots.

The executor makes the component parameters available as a new frame based on the context
variables, so `${title}` and `${eyebrow}` resolve inside the component. A slot's `SlotContent`
captures the original caller frame and is rendered when the matching `<comp:slot>` is reached.
Consequently expressions inside supplied fill content use the caller's scope rather than the
component parameter scope.

For this example, `eyebrow` is provided, so the conditional span renders; `${eyebrow}` and
`${title}` are HTML-escaped before output. The `actions` slot renders the supplied badge instead of
the component's "No actions" fallback. The implicit `<p>` fills `default` and replaces its fallback.
If no `actions` fill is passed, the fallback text in the component template is rendered.

In compiled mode, a call to a component of the same build that is statically valid can bypass steps 1 to 6:
the caller's generated renderer calls the component's generated renderer directly, with the parameter values
as Java arguments in contract order and the fills as one object that renders its own generated methods by
index; the component builds its `RenderFrame` only when its code needs one. `RenderProgramExecutor.bind` links
such a call only when the component of that name is rendered by the expected generated class, from the same
class loader, with the contract the caller was generated against and the same parameter order; any other call, and any call with a value
the generated code cannot resolve, goes through `ComponentRenderer` as described above
([direct component calls](compiled-templates.md#direct-component-calls)).

## Class responsibility map

| Area | Main classes | Responsibility |
|---|---|---|
| Annotation processing | `HarmoniaProcessor`, `AccessorModelBuilder`, `AccessorGenerator`, `DeclarationRegistryGenerator` | Read annotations, discover model types, and generate build-time declarations and direct accessors. |
| Gradle orchestration | `HarmoniaPlugin`, `GenerateHarmoniaRegistrySources`, `RegistryDiscoveryWorkAction`, `TemplateDiscovery` | Wire task dependencies, discover compiled/dependency contracts and HTML resources, and run validation/generation. |
| Parsing and validation | `HtmlTemplateParser`, `DirectiveNormalizer`, `TemplateValidator`, `ComponentCycleDetector`, `TemplateTypeValidator`, `ExpressionTypeValidator` | Build source-located ASTs and report structural, component-contract, cycle, and statically provable type errors. |
| Generated contracts | `RegistrySourceGenerator`, `ComponentRegistry`, `ComponentContract`, `ComponentRegistries` | Describe components and compose module registries without runtime package scanning. |
| Runtime setup | `RegistryTemplateLoader`, `HarmoniaTemplateEngine`, `RenderProgramCompiler`, `RenderProgram` | Load declared resources and prepare reusable instruction programs. |
| Runtime execution | `RenderProgramExecutor`, `RenderFrame`, `ExpressionEvaluator`, `ComponentRenderer`, `Escapers` | Apply directives, evaluate expressions, access models, compose slots/components, and write output. |
| Framework boundary | `HarmoniaAutoConfiguration`, `HarmoniaViewResolver`, `HarmoniaDevMode` | Adapt framework models and lifecycle to the framework-neutral `TemplateEngine`. |

## Important boundaries

- The Java component type describes a template contract; it is not a component instance factory.
- The annotation processor generates Java accessors and build-only metadata. The Gradle registry
  task parses and validates HTML and generates runtime registry classes.
- Template structure validation checks templates and component structure; static expression validation checks expressions where static contracts
  provide enough type information. Dynamic coverage is retained when information is incomplete.
- The runtime engine prepares parsed templates when resources are loaded; each render supplies
  values and writes to an `Appendable`.
- Generated accessors, component contracts, and the registry's explicit resource list are the
  runtime mechanism. Build-time class loading used for discovery is not the runtime lookup path.

## Related references

- [Template syntax and usage reference](reference.md)
- [Component authoring](components.md)
- [Validation stages and diagnostics](validation.md)
- [Spring integration](spring.md)
- [Native-image support](native-image.md)
