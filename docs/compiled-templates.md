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
  generated; `comp:slot` renders the supplied content or its fallback. See
  [Direct component calls](#direct-component-calls).

### Typed property reads

When the build knows the type of a value, from a component's `@Parameter` types or a page's
`@TemplateEntryPoint`, and that type is a non-generic model class with a generated accessor, the renderer
reads its properties with a direct Java call (`order.number()`) instead of going through the accessor.
Each direct call is guarded by an exact-class check: a `null`, a subclass, or any other value takes the
accessor path, which is the one the interpreter uses, so the output and the unresolved-value behaviour do
not change. Loop variables get the element type of the collection they iterate, and `comp:with` bindings
the type of their expression. Slot contents passed to a component keep the types of the caller's variables. Types from other modules, and maps, map entries and character sequences,
are still read through their accessor.

The build compiles the renderers that use direct reads against the application's classpath, in one
compiler run. A renderer that does not compile this way is generated again without direct reads, and the
build logs why; the template stays compiled and the build does not fail.

### Direct component calls

When a component of the same build has a generated renderer, a call to it can skip the runtime's component
machinery and call that renderer directly, with the parameter values as Java arguments and the slots as one
object that renders the caller's generated fill methods by index. The component's renderer uses the values
without looking them up by name, and builds the variable frame a runtime call would give it only when its
code needs one: a loop, an element or expression it hands to the runtime, or a call that passes slots.

A call is generated direct only when it is valid without the runtime's checks: every attribute is a declared
parameter, given once, as a `${...}` expression the generator compiles or as plain text; every parameter
the call omits has a literal or `null` default; the fills name declared slots, once each, and none only
forwards a slot the caller received; required slots are filled. Any other call goes through the runtime as
before, which reports contract errors and applies the rules a direct call does not reproduce.

The engine decides, once, when it binds renderers. A call is linked only when the component of that name is
rendered by the generated class the caller was built against, from the same class loader, with the same
contract (parameters, their types, requirement and defaults, and slots), and reads the parameter values in
the order the caller passes them. Otherwise, for example when a
template or a contract was replaced, or the component's renderer was not bound, that call site goes through
the runtime and the rest of the renderer stays compiled. At render time, a parameter value the generated code
cannot resolve also sends that call through the runtime, so unresolved-value policies are unchanged.

Components from other modules (component libraries) are always called through the runtime.

## What stays interpreted

Method calls, indexes, `@{...}` URLs, `#{...}` messages, `comp:raw` and a `comp:switch` with more than about 150 child
instructions are
handed back to the interpreter one element or expression at a time. A `comp:switch` that is too large is reported
at build time with an INFO message that gives the template and line. A compiled expression that meets a
missing or unresolved value also falls back to the interpreter for that expression, so the unresolved-value
policies (`THROW`, `EMPTY`, `LOG`, `ORIGINAL`) and error messages are unchanged.

The JVM limits a method to 64 KiB of bytecode, so large templates are generated as several small methods
(about 150 instructions each) that receive the enclosing loop variables as parameters; there is no practical
template size limit. As a safety net, the build trial-compiles any sizeable renderer, and if it still does
not fit it logs the template and leaves it interpreted instead of failing the build.

## Safety

A generated class carries the digest of its template and its instruction count. If the template does not
match (stale build output, edited resource), that template is interpreted.

## Choosing compiled or interpreted mode

Compiled mode is the default. There is nothing to enable: the Gradle or Maven plugin generates the renderers
during the build, and the engine uses them when they are present.

| You want | What to do |
|---|---|
| Compiled rendering (default) | Build with the Gradle plugin or the Maven plugin and run normally. |
| Interpreted rendering everywhere | Start the JVM with `-Dharmonia.compiled=false`. The generated classes stay in the jar but are not used. |
| Both in one JVM (tests, benchmarks) | Pass the flag to the constructor: `new HarmoniaTemplateEngine(resources, registry, true)` for compiled, `false` for interpreted. This takes precedence over the system property. |

The engine falls back to the interpreter on its own, template by template, when no generated class exists
(for example a template added after the build), when the template no longer matches the class generated
for it, or when a renderer was too large to compile. In development mode, an edited template is therefore
interpreted until the next build.

To check which mode a build uses, look for the `Harmonia*Compiled*` classes in the output
(`build/classes` for Gradle, `target/classes` for Maven, package `dev/harmonia/generated`).

## Performance

All numbers come from the repository's benchmark application (`benchmarks/spring-boot`, an order table with
a loop, conditionals, dynamic attributes and escaped text), on a developer machine.

In-process rendering, 200 rows, compared with the interpreter:

| Template | Speed-up |
|---|---|
| `orders.html` (no components) | about 4.7x |
| `orders-components.html` (components and slots) | about 8x |

Through Spring MVC and HTTP (wrk, 200 rows, JDK 27, `-Xms1g -Xmx1g`, the runner's default settings), where
Tomcat and Spring add a fixed cost:

| Engine | Requests/s | Allocation per request |
|---|---|---|
| Harmonia, compiled | about 33 800 | 111 KiB |
| Harmonia, interpreted | about 15 600 | 120 KiB |
| jte (precompiled) | about 31 300 | 142 KiB |
| Thim | about 34 100 | 151 KiB |
| Thymeleaf | about 2 600 | 1 918 KiB |

Results depend on the template, the JVM and the hardware; measure with your own pages. To reproduce them,
see the [benchmark README](../benchmarks/spring-boot/README.md): `/benchmark/harmonia` is compiled,
`/benchmark/harmonia-interpreted` is the interpreter. `CompiledModePerformanceTest` fails the build if
compiled rendering is less than 1.8 times faster than the interpreter.
