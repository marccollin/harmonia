# Harmonia core

`harmonia-core` implements the framework-neutral template engine. It parses template sources,
validates template structure and expressions, prepares reusable render programs, and renders HTML
using the contracts defined in `harmonia-api`.

The module serves two callers: build tooling uses its parsers and validators before packaging an
application, and framework adapters use its engine at runtime. It depends on `harmonia-api` and
JDK classes, not on Spring, Quarkus, Micronaut, or an external HTML or expression engine.

For template syntax, see the [template reference](../docs/reference.md) and
[grammar](../docs/grammar.md). The [technical reference](../docs/technical-reference.md) follows a
component through the complete build and rendering lifecycle.

## Where it fits

The annotation processor generates model accessors and Java declaration metadata. The Gradle
plugin uses core to parse and validate templates against those declarations, then generates the
runtime registries. At runtime, a framework adapter supplies the registry and template resources
to the core engine:

```text
Build time
  processor declarations + HTML resources
    -> core parsing and validation
    -> Gradle-generated runtime registries

Runtime
  registry + template resources
    -> core engine construction and program preparation
    -> render context + prepared program
    -> HTML written to an Appendable
```

Core does not run annotation processing, generate Java registry sources, discover controllers, or
manage HTTP responses. Those responsibilities stay in the processor, build plugin, and framework
adapters respectively.

## Sources, parsing, and normalization

`SourceResource` carries a logical template path, source content, SHA-256 digest, origin, and optional
modification time. `SourceResource.of(...)` normalizes the path and computes the digest from UTF-8
content. Paths are classpath-relative rather than machine-specific filesystem locations.

`HtmlTemplateParser` uses `HtmlTokenizer` to build a source-located `Template` tree. Elements,
attributes, text, comments, and doctypes retain `SourceSpan` information for diagnostics.
`ExpressionParser` builds expression trees, while `MessageExpressionParser` handles message keys
and arguments.

The HTML parser implements Harmonia's supported subset, not a browser's error-recovering HTML
parser. For example, it rejects mismatched or missing closing tags and self-closing non-void
elements. Templates should follow the grammar rather than depend on browser repair.

Before a template becomes a render program, `DirectiveNormalizer` and `ComponentNormalizer`
validate and normalize directive and component forms. The same parsed representations underpin
build-time checking and runtime preparation.

## Build-time validation

Core exposes separate validation stages; the build plugin supplies templates and contracts and
coordinates their use.

| Stage | Main classes | Checks |
|---|---|---|
| Structure and component contracts (Tier 1) | `TemplateValidator` | Directive structure, component calls, declared parameters, and slot/fill contracts. It also extracts slot declarations from component templates. |
| Component dependencies | `ComponentCycleDetector` | Cycles in component-template calls. |
| Expression types (Tier 2) | `TemplateTypeValidator`, `ExpressionTypeValidator` | Variable, property, call, index, operand, and component-argument types where static contracts provide enough information. |

`TemplateTypeValidator` builds root scopes from component parameter contracts or
`TemplateEntryPointContract` roots. A template without either starts with an incomplete root scope.
`TypeScope`, `TypeSystem`, `TypeSignatureParser`, and `CallableResolver` support nested scopes,
generic type signatures, member lookup, and overload resolution.

Validation distinguishes invalid expressions from expressions whose types cannot be established.
`TemplateValidationResult` contains diagnostics and `ValidationCoverage`; `DynamicReason` records
why a check remained dynamic. Dynamic coverage is not proof that an expression is valid, and
static validation does not guarantee that every runtime value is present.

Engine construction parses and normalizes templates, but does not automatically run this complete
build-time validation pipeline. Callers constructing an engine without the build plugin must
arrange any additional validation they require.

## Runtime setup

`RegistryTemplateLoader.load(...)` reads only the classpath paths listed by
`ComponentRegistry.templateResources()`, using UTF-8. Missing or unreadable declared resources
fail explicitly; the loader does not scan packages or replace missing templates.

`HarmoniaTemplateEngine` accepts either resources and a `ModelAccessorRegistry`, or resources and
a `ComponentRegistry`. The second form enables component rendering as well as model access.
`fromStrings(...)` is a convenient way to construct an engine from in-memory templates; it supplies
an empty accessor registry and does not enable components.

During construction, the engine:

1. Parses each source into a template tree.
2. Uses `RenderProgramCompiler` to normalize and lower the tree into a `RenderProgram` containing
   immutable instruction lists.
3. Prepares directive lookups, parsed expressions, interpolation segments, and element attribute
   metadata in `RenderProgramExecutor`.
4. Connects a `ComponentRenderer` when a component registry is available.

This work is reused across renders of that engine instance. The programs are interpreted render
instructions. In compiled mode, a Java renderer generated at build time runs instead of them for
each template that has one, and the programs remain the fallback (see
[Compiled templates](../docs/compiled-templates.md)).

The engine's resource set is fixed at construction. Changes to template content require a new
engine; file watching and reload lifecycle belong to the surrounding adapter.

## Rendering a template

For an in-memory template that uses only variables and built-in value access:

```java
import dev.harmonia.api.render.RenderContext;
import dev.harmonia.core.HarmoniaTemplateEngine;
import java.util.Map;

HarmoniaTemplateEngine engine = HarmoniaTemplateEngine.fromStrings(Map.of(
        "greeting.html", "<p comp:text=\"${name}\">Name</p>"));

String html = engine.renderTemplate(
        "greeting.html", RenderContext.strict(Map.of("name", "Ada & Grace")));
// html is "<p>Ada &amp; Grace</p>"
```

The `TemplateEngine` contract also accepts an `Appendable`, allowing an adapter to write to its
chosen output target instead of building a complete string.

For each invocation, `RenderProgramExecutor` creates a `RenderFrame` containing the context
variables. Frames provide nested scopes for iteration variables and `comp:with` bindings. On an
ordinary element, iteration precedes local bindings and conditionals, followed by attributes,
content, and children.

`RenderContext` supplies variables, locale, unresolved-value policy, diagnostics, and message
resolution. Its variable map is copied, but referenced model objects are not deep-copied. Models,
accessors, message resolvers, and output targets remain caller-owned.

Expression syntax and lookup plans are prepared ahead of time; expression **values** are evaluated
against the current frame on each occurrence. Core does not memoize getter or callable results
across occurrences, since those operations can depend on changing state.

## Expressions, output, and failures

`ExpressionEvaluator` resolves frame variables, map properties, and built-in indexes such as
list, array, and string access. Domain-model properties and calls use `ModelAccessorRegistry`
and generated `ModelAccessor` member IDs. The evaluator caches accessor and property lookup
metadata by runtime class; it has no reflective fallback for domain-model access.

Missing variables or members follow the context's `UnresolvedValuePolicy`: throw, warn and render
empty output, render empty output, or keep the expression text. A resolved `null` value is distinct
from an unresolved lookup. `RenderContext.strict(...)` selects the throwing policy.

`Escapers` handles text and attribute escaping and URL safety checks. `comp:text` escapes its
value; `comp:utext` deliberately writes unescaped markup. Treat unescaped output as a trusted-input
boundary, not as HTML sanitization. Message expressions use the context's `MessageResolver` and
locale.

Unknown templates or components and invalid runtime component inputs raise `RenderingException`.
Writing to the supplied output can propagate `IOException`. Rendering to an `Appendable` is not
transactional: a failure can leave previously written output in the destination.

Rendering is synchronous. Core does not unwrap reactive publishers, suspend while awaiting model
values, or provide a backpressure-aware output protocol. An adapter must resolve asynchronous
inputs and manage scheduling outside this engine.

## Components and slots

`ComponentRenderer` resolves a component name through its registry contract and selects the
prepared program for the contract's template path. It evaluates call attributes in the caller's
frame, applies parameter defaults, and checks required and unknown parameters and slots.

The component executes in a new frame built from context variables and its effective parameters;
it does not inherit the caller's loop or local bindings as component variables. Supplied slot
content captures the caller's frame, so expressions inside a fill use the caller's scope. A slot
without supplied content renders its template fallback.

Ordinary children of a component call fill a declared `default` slot, or are exposed as implicit
`children` when no default slot is declared. Explicit fills and implicit default content cannot
both supply the same default slot.

Java component types describe contracts; rendering does not instantiate those types.

## Registry composition and cache utilities

`ComponentRegistries.compose(...)` combines module registries in deterministic module-ID order.
It checks registry-version compatibility, duplicate module IDs and component names, conflicting
static type contracts, and duplicate template ownership. The composed registry provides component
contracts, resources, static types, entry points, and accessor lookup.

Core also provides `DefaultFragmentCache`, a synchronized, bounded in-memory cache, and
`CanonicalValueEncoder`, which encodes cache-key inputs with length-prefixed structure. Unsupported,
cyclic, or oversized value graphs are non-cacheable. Custom `CacheKeyEncoder` implementations can
support domain values.

These are cache utilities, not automatic component caching: `HarmoniaTemplateEngine` and
`ComponentRenderer` do not consult the fragment cache. A caller integrating caching must build a
complete output identity and store only successfully completed output. See the
[caching guide](../docs/caching.md) for context partitioning and invalidation requirements.

## Working on core

| Package | Responsibility |
|---|---|
| `source`, `ast`, `parser` | Source identity, positions, template and expression trees, parsing, and normalization. |
| `validation`, `type`, `diagnostic` | Structural and type checking, coverage, and source-located diagnostics. |
| `render.program` | Lowering templates into reusable instruction programs. |
| `render`, `expression` | Execution, scoped values, component composition, expression evaluation, and escaping. |
| `registry`, `cache` | Registry composition and explicit fragment-cache utilities. |

When adding a directive or expression form, keep parsing, normalization, static validation,
preparation, and execution aligned. Add coverage for both valid use and source-located failures;
an implementation that only renders the new syntax leaves the build-time contract incomplete.
Preserve escaping and unresolved-value behavior when changing evaluation or output paths.

Tests under `src/test/java` cover parsing, expression validation, rendering, components, registry
composition, caching, security behavior, and dependency boundaries. Run focused tests while
developing, then the module checks:

```shell
./gradlew :harmonia-core:test :harmonia-core:javadoc
```

For renderer performance work, the [Spring Boot benchmark](../benchmarks/spring-boot/README.md)
provides an end-to-end workload. Keep throughput measurements separate from allocation and core
execution evidence; HTTP results include framework and transport costs.
