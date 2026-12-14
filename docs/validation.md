# Validation and registries

Declaration checks run during annotation processing. They verify declarations, parameter names/defaults, accessible
types, supported accessor signatures, stable module IDs, and generated-name collisions.

Template structure validation runs in the Gradle registry-generation task. It parses templates and verifies component
existence, duplicate names, supplied and required parameters, supplied and required slots, slot/fill
structure, and component cycles. It reports source path, one-based line/column, component, subject,
and related cycle locations where applicable.

Static expression validation follows template structure validation in the same registry-generation task. It validates variables, properties,
indexes, explicitly callable methods, operators, directive scopes, component arguments, and
localized-message arguments whenever their static contracts are known. Component roots come
directly from `@Parameter` declarations. Full views opt in with `@TemplateEntryPoint`.

Every top-level expression is classified as:

- **valid**: its type and operations were proven;
- **invalid**: a deterministic incompatibility was proven and fails the build;
- **dynamic**: static information was insufficient, so runtime-compatible behavior is preserved.

The task emits a stable summary such as:

```text
Static expression coverage: valid=42, invalid=0, dynamic=3 [OBJECT_TYPE=2, RAW_MAP=1]
```

Dynamic coverage is expected for `Object`, raw collections/maps, unbounded generic values, model
types from registry 1.0 dependencies, and full views without entry-point metadata. Dynamic does not
mean invalid, and Harmonia never guesses an unknown member from incomplete metadata.

To keep coverage from degrading, set `maxDynamicPercent` (Gradle extension) or
`<maxDynamicPercent>` (Maven plugin), a value from 0 to 100 (default 100, disabled). The build fails
with `DYNAMIC_COVERAGE_EXCEEDED` when the share of dynamic expressions exceeds it.

Generated registries are immutable Java code. They have a semantic registry version: incompatible
major versions fail the build; additive compatible minor versions may compose. Duplicate component
names fail. Inputs are sorted and generated code contains no timestamps, absolute paths, metadata
parser, package scan, `Class.forName`, or runtime `ServiceLoader`.

## Diagnostic catalog

| Code | Meaning |
|---|---|
| `TEMPLATE_SYNTAX` | Invalid HTML/template structure or syntax |
| `EXPRESSION_SYNTAX` | Invalid expression grammar |
| `UNKNOWN_COMPONENT` / `DUPLICATE_COMPONENT` | A component cannot resolve or conflicts |
| `UNKNOWN_PARAMETER` / `MISSING_PARAMETER` | A supplied parameter is invalid or a required input is absent |
| `UNKNOWN_SLOT` / `MISSING_SLOT` | A supplied slot is invalid or a required fill is absent |
| `COMPONENT_CYCLE` | A direct or indirect component rendering cycle |
| `ACCESSOR_GENERATION` | A required direct data accessor could not be generated |
| `UNRESOLVED_VALUE` | Runtime access was unavailable under the selected policy |
| `REGISTRY_INVALID` / `REGISTRY_INCOMPATIBLE` | A registry is invalid or has an incompatible major version |
| `UNKNOWN_VARIABLE` | A complete typed scope does not declare the referenced variable |
| `UNKNOWN_MEMBER` | A known target type does not expose the referenced property |
| `INVALID_INDEX` | An index kind or key type is incompatible |
| `INVALID_CALL` | A method is unavailable, incompatible, or ambiguously overloaded |
| `INVALID_OPERAND` | An operator cannot accept the inferred operand types |
| `TYPE_MISMATCH` | A component argument is incompatible with its parameter contract |
| `ENTRY_POINT_INVALID` | Full-view entry-point declarations conflict or are inconsistent |

Diagnostics are stable API identifiers; use their code rather than prose for automation.

## Migration and partial coverage

Registry 1.1 adds static types and entry points through backward-compatible default methods.
Dependencies generated as 1.0 still compose, render, and participate in template structure validation; operations that
need their missing static metadata are counted as dynamic. No registry-major upgrade is required.

To improve coverage incrementally:

1. replace broad `Object` component parameters with their actual model type where practical;
2. give maps concrete key/value generic arguments;
3. avoid raw collections when element access should be checked;
4. add `@TemplateEntryPoint` to public model records for full views.

Existing dynamic maps, `Object` values, and untyped views remain supported. Static expression validation does not inspect
controller mutations or execute application code.
