# Harmonia annotation processor

`harmonia-processor` turns Harmonia annotations on application model types into Java source during
compilation. Its output gives the build enough information to validate templates and gives the
runtime direct, generated access to model properties and explicitly exposed methods.

The processor is a build-time component. It does not parse templates, render HTML, or create the
final runtime component registry. Those jobs belong to the Gradle validation and registry-generation
steps described in the [technical reference](../docs/technical-reference.md).

## Where it fits

With the Harmonia Gradle plugin applied, the main Java compilation runs the processor. The generated
declarations are then read by the Gradle registry task, which validates templates and generates the
module and application registries:

```text
compileJava
  └─ HarmoniaProcessor
       ├─ direct model accessors
       ├─ model-accessor registry
       └─ build-only declaration registry
            └─ Gradle template validation and runtime registry generation
```

The plugin configures the processor and its options. Application and component modules normally do
not need to invoke `HarmoniaProcessor` directly; add the processor to the annotation-processor path
when configuring a build without the plugin.

## What the processor reads

The processor handles these type annotations from `harmonia-api`:

| Annotation | Purpose |
|---|---|
| `@Component` | Declares a reusable component's template name and template path. Its type's `@Parameter` declarations form the component contract. |
| `@TemplateEntryPoint` | Associates a template path with a model type so the build can validate expressions in a full view. |
| `@HarmoniaNativeAccess` | Adds explicitly listed model types to generated accessor coverage, including types not otherwise reachable from component or entry-point models. |

`@Parameter` is read from component fields, zero-argument methods, record components, and
constructor parameters. For ordinary classes, annotated constructor parameters are included along
with annotated members. For records, record components define the parameters. The parameter name
defaults to the field or record-component name, the name derived from a `getX()` or `isX()` method,
or the constructor argument name.

The processor checks component and parameter names, duplicate declarations, component and
entry-point visibility, nonblank template paths, and parameter default-value consistency. Defaults
are represented as strings in the declaration metadata. The processor validates numeric and boolean
defaults against primitive or boxed types; string defaults are accepted as string literals.

## Model access and type discovery

Model types are discovered from component parameter types and entry-point properties. Discovery
recurses through arrays, generic arguments, wildcard bounds, and type-variable bounds. Explicit
`@HarmoniaNativeAccess` types are included as additional roots.

For each discovered type, `AccessorModelBuilder` selects members that generated source can call
directly:

- Record components, public instance fields, and public zero-argument `getX()` methods are exposed
  as properties. A public zero-argument `isX()` method is a property when it returns `boolean`.
- Public, non-static, non-abstract, non-void methods annotated with `@TemplateCallable` are exposed
  as callable methods, unless excluded by the safety filters below. The template-visible name is
  the Java method name.
- An eligible, non-annotated `get` method with one argument is exposed as an index operation.
- Methods declared by `Object`, overrides of `Object` methods, and methods with common mutator
  prefixes (such as `set`, `add`, `put`, or `update`) are excluded. The mutator-name filter also
  applies to annotated callable methods.

Generated accessors make typed Java calls to these members and identify them with deterministic
per-model member IDs. The accessor registry maps exact model `Class<?>` values to their accessors.
The runtime can therefore access registered models without reflective property lookup.

Generated accessors require public, source-accessible model types and members. Types nested inside
other types must also be public for the generated package to reference them.

## Generated source

All processor-generated types are written to `dev.harmonia.generated`. The standard output includes:

- One `HarmoniaAccessor_...` class per discovered model type, implementing the API's
  `ModelAccessor`.
- `HarmoniaModelAccessors`, implementing `ModelAccessorRegistry` and mapping model classes to
  generated accessors.
- A build-only declaration class, normally named `HarmoniaComponentDeclarationRegistry` (the
  Gradle plugin adds a project-specific suffix). It contains component declarations and parameters,
  static member signatures, entry-point roots, the module ID, and the accessor-registry class name.
  For each property it also records the Java member that reads it, used by compiled renderers for
  direct reads.

The declaration class is an intermediate input to Gradle validation, not the runtime registry.
After validation succeeds, the Gradle plugin generates runtime registries and providers that
compose declarations from the module and its dependencies.

The processor reports invalid declarations through compiler error diagnostics. Source-file
creation or writing failures are also reported as compilation errors. It advertises Java 17 source
support and uses the compiler's `Filer` and language-model APIs rather than loading application
model classes to inspect them.

## Processor options

The processor supports the following annotation-processing options:

| Option | Meaning | Default |
|---|---|---|
| `harmonia.moduleId` | Stable identifier recorded in the build-only declaration registry. | `unnamed`, or the package of a discovered model when available. |
| `harmonia.declarationRegistryName` | Simple name for the build-only declaration-registry class. | `HarmoniaComponentDeclarationRegistry`, followed by the module ID in PascalCase when `harmonia.moduleId` is set (`com.acme:app` gives `HarmoniaComponentDeclarationRegistryComAcmeApp`). |

The Gradle plugin sets both options. With Maven, set `harmonia.moduleId` to the same value as the
`harmonia-maven-plugin` `moduleId`; the registry name is then derived identically on both sides.

## Working on the processor

The processor implementation is under `src/main/java/dev/harmonia/processor`:

- `HarmoniaProcessor` collects annotations, validates declarations, discovers model types, and
  coordinates generation.
- `access/AccessorModelBuilder` determines which members templates may access and assigns stable
  IDs.
- `access/AccessorGenerator` and `access/AccessorRegistryGenerator` generate direct accessors and
  their lookup registry.
- `registry/DeclarationRegistryGenerator` generates the build-only declaration metadata consumed
  by the Gradle plugin.
- `model` contains immutable declaration records passed between collection and generation.

The tests compile small Java fixtures with the JDK compiler and inspect or load the generated
classes. When changing collection rules, member eligibility, generated signatures, or declaration
metadata, update the corresponding processor tests and verify with:

```shell
./gradlew :harmonia-processor:test :harmonia-processor:javadoc
```
