# Compiled templates

At build time Harmonia generates one Java class per template. At runtime the engine uses it instead of
walking the template with the interpreter. The output is byte-for-byte identical; only the speed changes.

Generation is automatic with the Gradle plugin and the Maven plugin. Nothing has to be changed in the
templates or in the application.

## What is compiled

- Static markup, elements, `comp:each`, `comp:if`, `comp:unless`, `comp:text`, `comp:utext`, start tags,
  `comp:attr-*`, `comp:class-*` and `${...}` interpolations in text and attributes.
- Expressions made of variables, property reads, literals, `not`, unary `-`, `+ == != < <= > >= and or`,
  `?:` (elvis) and the ternary operator. Property reads use a per-site cache.
- Component calls: parameter expressions, the content of `comp:fill` and the implicit slot content are
  generated; `comp:slot` renders the supplied content or its fallback.

## What stays interpreted

Method calls, indexes, `@{...}` URLs, `#{...}` messages, `comp:with`, `comp:raw` and `comp:switch` are
handed back to the interpreter one element or expression at a time. A compiled expression that meets a
missing or unresolved value also falls back to the interpreter for that expression, so the unresolved-value
policies (`THROW`, `EMPTY`, `LOG`, `ORIGINAL`) and error messages are unchanged.

A very large template can exceed the JVM limit of 64 KiB of bytecode per method. The build detects this
with a trial compilation of any sizeable renderer, logs the template, and leaves it interpreted instead of
failing the build.

## Safety

A generated class carries the digest of its template and its instruction count. If the template does not
match (stale build output, edited resource), that template is interpreted.

To turn the feature off, start the JVM with `-Dharmonia.compiled=false`.

## Performance

On the benchmark application (200 rows, JDK 27), compared with the interpreter:

| Template | Speed-up |
|---|---|
| `orders.html` (no components) | about 3.5x |
| `orders-components.html` (components and slots) | about 3.7x |

Results depend on the template and the JVM; measure with your own pages.
