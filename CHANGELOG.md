# Changelog

All notable changes to Harmonia are documented here.
The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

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

[Unreleased]: https://github.com/marccollin/harmonia/compare/v0.4.0...HEAD
[0.4.0]: https://github.com/marccollin/harmonia/compare/v0.3.0...v0.4.0
[0.3.0]: https://github.com/marccollin/harmonia/compare/v0.2.0...v0.3.0
[0.2.0]: https://github.com/marccollin/harmonia/compare/v0.1.1...v0.2.0
[0.1.1]: https://github.com/marccollin/harmonia/compare/v0.1.0...v0.1.1
[0.1.0]: https://github.com/marccollin/harmonia/releases/tag/v0.1.0
