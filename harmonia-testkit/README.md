# Harmonia testkit

`harmonia-testkit` provides shared fixtures and assertion helpers for testing Harmonia. Its goal is
to keep regression checks consistent across modules and framework adapters without duplicating
test infrastructure.

It is a small collection of utilities, not a test runner or an automatic template-validation
suite. Tests still construct the engine, invoke validators or build tooling, and choose which
results to check.

## When to use it

Use the testkit when a test needs to compare rendered output with a reference, verify a
source-located diagnostic, inspect generated Java source, or exercise a framework adapter with
controlled template resources.

The module belongs on the test classpath, not in an application's runtime dependencies. Within
this repository, a consumer can declare:

```kotlin
dependencies {
    testImplementation(project(":harmonia-testkit"))
}
```

The testkit exposes `harmonia-core` as an API dependency and uses JUnit Jupiter assertions.
Consumers still need their normal test-runner configuration.

## Available helpers

| Helper | What it provides |
|---|---|
| `DiagnosticAssertions` | Checks a validation diagnostic's code, resource path, and starting line. |
| `FixtureLoader` | Reads a classpath fixture as UTF-8 text, failing if it is missing or unreadable. |
| `GoldenAssertions` | Compares reference output with actual output after normalizing CRLF line endings and removing trailing whitespace at the end of the string. |
| `GeneratedSourceAssertions` | Compares two generated source strings for exact equality, or checks for an expected class-name reference. |
| `FrameworkConformance` | Creates a minimal registry and render context for shared framework tests, and checks for the expected greeting. |
| `MutableTemplateClassLoader` | Supplies template resources from an in-memory map that tests can update to exercise development reload. |

## Validation diagnostics

`DiagnosticAssertions.assertDiagnostic(...)` checks the diagnostic's structured identity and
location rather than depending on message wording:

```java
DiagnosticAssertions.assertDiagnostic(
        diagnostic,
        DiagnosticCode.UNKNOWN_COMPONENT,
        "views/store.html",
        12);
```

This is useful when a change must preserve both the reported error category and its source
location. It does not check severity, message, column, or the remaining source span; assert those
separately when they are part of the behavior under test.

## Reference output and generated source

`FixtureLoader.read(owner, resourcePath)` loads a resource using the supplied class's
`getResourceAsStream` rules. A path beginning with `/` is classpath-root-relative; other paths are
relative to the class's package.

`GoldenAssertions.assertNormalizedEquals(expected, actual)` is intended for reference-output
tests. It tolerates Windows-versus-Unix line endings and whitespace at the end of the output, but
does not parse HTML, reorder attributes, or ignore whitespace throughout the document. Differences
in markup and internal spacing remain visible.

`GeneratedSourceAssertions.assertDeterministic(first, second)` checks exact source equality across
two outputs. `assertContainsDirectReference(source, binaryClassName)` checks that the supplied text
occurs in the source. These are focused assertions: they do not compile the generated source or
prove that it avoids reflection. Tests requiring those guarantees must compile or inspect the
output separately.

## Framework fixtures and reload tests

`FrameworkConformance.applicationRegistry(...)` creates a minimal registry declaring the supplied
template paths and a `name` root for each template. It has no components and an empty model-accessor
registry. It is intended for simple adapter tests, not for testing full component composition or
generated domain-model access.

`FrameworkConformance.context(name)` supplies that root in a strict render context.
`assertGreeting(output)` checks that output contains `Hello Harmonia`; use an exact comparison when
the complete response matters.

`MutableTemplateClassLoader.put(path, content)` installs or replaces an in-memory resource.
Subsequent resource reads receive the updated UTF-8 content; resources not present in the map fall
back to the parent class loader. This lets tests change templates without editing files or relying
on filesystem polling.

The class loader does not reload the engine itself. The test must invoke the adapter's reload
mechanism and verify the resulting output.

## Scope and maintenance

Keep helpers focused on behavior shared by multiple tests. Framework bootstrapping, HTTP clients,
and application-specific models belong in their respective test modules.

The testkit does not replace the parser, renderer, or validators described in the
[core developer guide](../harmonia-core/README.md). It helps tests assert their results. Changes to
normalization or shared fixtures can affect assertions across several modules, so preserve existing
comparison semantics and run the consuming tests when modifying these helpers.
