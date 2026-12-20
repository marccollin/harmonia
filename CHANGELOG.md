# Changelog

All notable changes to Harmonia are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [0.6.0] - 2026-12-20

### Added
- Development mode: `harmonia.development-sources` lists directories, such as `src/main/resources`,
  read before the class path, so saving a template is enough to see it. Spring, Quarkus and Micronaut
  share the same development engine, `DevelopmentTemplateEngine`, in core.
- Templates: maps and collections expose read-only members. A `Map` has `values()`, `keySet()`,
  `get()`, `isEmpty()`, `containsKey()` and `containsValue()`; a `Collection` has `isEmpty()` and
  `contains()`. Iterating a map gives entries typed as `Map.Entry<K,V>` with `key` and `value`.
- Validation follows type arguments at every level, so with a `Map<String, List<Product>>`,
  `groups.get('a')[0]` is a `Product`. Type arguments of user-defined parameterized types are
  substituted whatever the type parameter is named, and the annotation processor records type
  parameter bounds, used for raw and wildcard uses.
- Type signatures: type-use annotations such as `List<@NonNull Product>` are skipped instead of
  failing validation, bounded type parameters are parsed, and simple names of `java.lang` types and
  `java.util` collections are resolved.
- CI: a job runs the Spring starter and Spring integration tests against Spring Boot 4
  (`-PspringBootVersion=<version>`).

### Changed
- Development mode: each request compares the modification time and size of the template files
  instead of reading and hashing every template, about 25 times cheaper; the templates are read again
  only when one changed, and the engine is rebuilt only when their content did.
- Compiled templates: a direct component call passes its parameter values as Java arguments and its slots as
  one object per call that renders the caller's fill methods by index, and the component builds its variable
  frame only when its code needs one. About 12% faster and 16% less allocation on the component benchmark
  page. Gradle generator version bumped to 5.
- Compiled mode: values that are exactly a JDK number or boolean (`Integer`, `Long`, `BigDecimal`, `Boolean`,
  ...) are written to text and `comp:attr-*` output without the escape scan, since their text cannot contain a
  character that needs escaping. Subclasses and any other type are escaped as before.
- Compiled mode: properties of values whose type the build knows (`@Parameter`, `@TemplateEntryPoint`, loop
  variables over typed collections) are read with direct Java calls, guarded by an exact-class check that
  falls back to the generated accessor. About 30% faster and 37% less allocation on the benchmark page.
- The annotation processor records, in the build-only declaration registry, which Java member reads each
  property. Declaration registries from older processors still work, without typed reads.
- Oversized compiled renderers are trial-compiled against the application classpath.
- Rendering: the `comp:each` loop state (`index`, `count`, `first`, ...) is only built for an item when it is
  read, in compiled and interpreted modes, instead of once per item.
- Rendering: HTML escaping skips letters and most text with a single comparison per character.
- Compiled templates: calls between components of the same build call the component's generated renderer
  directly, with the parameters it reads passed as Java arguments, when the call is valid without the
  runtime's contract checks. The engine links each such call when it binds renderers, only to the generated
  class and contract the caller was built against, reading the parameter values in the caller's order; any other call, or a value the generated code cannot
  resolve, goes through the runtime as before. About 25% faster on the component benchmark page.
- Build: renderers are generated in three steps (plain, then with typed reads and direct calls, then trial
  compiled together), so a renderer that does not compile with them is generated plainly.
- Compiled templates: the content of `comp:fill` and the implicit slot content read the caller's typed
  variables directly too.
- Benchmarks: `orders-components.html` has a `@TemplateEntryPoint` (`ComponentsPage`), like `orders.html`,
  so its expressions are checked at build time and its compiled renderer reads `Order` properties directly.
- Build: renderers with direct property reads are trial-compiled against the application classpath, in
  one compiler run. One that does not compile is generated again without direct reads, with a message
  giving the compiler error, instead of failing the build.
- Rendering: component calls keep the resolved component in their call-site plan, share one parameter-name
  array per call site, and use the parameter values evaluated by compiled renderers without copying them.
  Parameter, slot and variable names are interned, so lookups by generated renderers match by identity.
  About 25% faster on the component benchmark page.

### Removed
- Fragment cache utilities: `FragmentCache`, `CacheKey`, `CacheKeyEncoder` and `CacheStatistics` in
  `harmonia-api`, `DefaultFragmentCache` and `CanonicalValueEncoder` in `harmonia-core`, and the
  caching guide. The engine never used them; an application that needs to cache a fragment can cache
  the String returned by `renderComponent` with its framework's cache.

## [0.5.0] - 2026-12-17

### Added
- Compiled mode: the Gradle and Maven plugins generate a Java renderer per template at build time.
  Templates whose renderer would be too large are interpreted instead (a log message is emitted for
  oversized `comp:switch` elements). See `docs/compiled-templates.md`.
- `comp:block`: an element that renders only its content, without its own tags (interpreted and compiled).
- `comp:each`, `comp:with`, `comp:if` and `comp:unless` can be applied on component calls.
- Component parameters can mix text and expressions (`title="Hello ${name}"`).
- HTTP benchmark comparing compiled and interpreted modes, and a performance test.
- Parser tests: edge cases and seeded fuzzing of the HTML template parser.

### Changed
- **Behaviour change:** `comp:with` bindings are evaluated sequentially, like Thymeleaf: each binding
  sees the previous ones (`comp:with="a=${x}, b=${a}"`). Previously all bindings were evaluated against
  the outer scope. When a name is repeated, the last one wins.
- `comp:with` is split on commas outside brackets and strings, and uses a single frame layer per element.
- A `<` that cannot start markup (not followed by a letter, `/`, `!` or `?`) is plain text, and `${...}` /
  `#{...}` in text are skipped when looking for the next tag, so `${a < b}` works in text.
- Rendering: fewer allocations (variable lookup, component calls, escaping written directly, presized buffers).
- Build: Gradle 9.9.4.
- Maven: stale compiled renderers are removed before generation.

## [0.4.0] - 2026-12-15

### Changed
- Rendering: directives (`comp:each`, `comp:if`, `comp:with`, ...) and element kinds are resolved
  once at preparation time instead of on every render (~40% faster on the benchmark page).
- Rendering: variable scopes use a layer array and a dedicated loop layer instead of a map per
  iteration (~3-5% faster).
- Rendering: component calls resolve contracts, templates and slot/parameter names once, and
  class tokens are split without a regex (~25% faster on a component-heavy page).
- Rendering: start tags with dynamic attributes or merged classes no longer allocate a map and a
  set per element (~8% faster on a component-heavy page).
- Rendering: component calls compute their parameter and slot plan once per call site (~9% faster on
  a component-heavy page).
- Rendering: component calls layer their parameters over the shared model instead of copying it twice
  (~17% faster on a component-heavy page).
- Spring MVC and Micronaut views batch their output through the new `BufferedAppendable` instead of
  appending to the response writer piece by piece (~30% more requests/s on a 200-row page).
- Rendering: HTML escaping makes a single pass and returns the original string when nothing needs
  escaping (about 2% faster on the benchmark pages, which escape often; more on typical pages).
- Benchmarks: the HTTP benchmark runner is now a single-file Java program
  (`java benchmarks/spring-boot/scripts/Benchmark.java`) replacing `benchmark.py`; Python is no longer
  required (wrk still is).

## [0.3.0] - 2026-12-14

### Added
- Slot forwarding: a `comp:slot` inside a `comp:fill` passes the received slot to a child
  component. Previously it silently rendered its fallback.
- Build-time check: forwarding an optional slot into a required slot of a child component is now
  a validation error instead of a render-time failure.
- Spring Boot starter: the generated `ComponentRegistry` is registered automatically when a
  `ComponentRegistryProvider` is on the classpath; an application-defined bean still wins.
- Build option `maxDynamicPercent` (Gradle extension and Maven plugin): fails the build with
  `DYNAMIC_COVERAGE_EXCEEDED` when the share of statically unverified expressions exceeds the
  threshold. Disabled by default.
- Spring WebFlux support in the starter: a reactive `ViewResolver` that resolves asynchronous model
  attributes, renders off the event loop, and optionally streams the page in chunks
  (`spring.harmonia.streaming`, `spring.harmonia.chunk-size`).

### Changed
- `harmonia-spring-boot-starter` no longer brings `spring-webmvc` transitively. Applications
  already using `spring-boot-starter-web` are unaffected; add the web starter you use explicitly.
- The Spring MVC view resolver is registered by a separate `HarmoniaWebMvcAutoConfiguration`.

## [0.2.0] - 2026-12-14

### Added
- Maven support: new `harmonia-maven-plugin` (goal `generate`) validating templates and
  generating component registries. Gradle remains fully supported. See [docs/maven.md](docs/maven.md).
- `harmonia-build-tools`: build-tool neutral validation and registry generation, shared by the
  Gradle and Maven plugins.
- Maven Wrapper and Maven POMs (`harmonia-parent`) alongside the Gradle build.
- The annotation processor derives the registry name from `-Aharmonia.moduleId`.

### Changed
- `harmonia-gradle-plugin` delegates to `harmonia-build-tools`; Gradle behavior is unchanged.

## [0.1.1] - 2026-12-13

### Fixed
- `HarmoniaViewResolver` was never registered in Spring MVC applications.

## [0.1.0] - 2026-12-13

- Initial release.

[Unreleased]: https://github.com/marccollin/harmonia/compare/v0.6.0...HEAD
[0.6.0]: https://github.com/marccollin/harmonia/compare/v0.5.0...v0.6.0
[0.5.0]: https://github.com/marccollin/harmonia/compare/v0.4.0...v0.5.0
[0.4.0]: https://github.com/marccollin/harmonia/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/marccollin/harmonia/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/marccollin/harmonia/compare/v0.1.1...v0.2.0
[0.1.1]: https://github.com/marccollin/harmonia/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/marccollin/harmonia/releases/tag/v0.1.0
