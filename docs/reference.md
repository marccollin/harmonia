# Harmonia template reference

Harmonia templates are UTF-8 HTML documents or fragments. Ordinary HTML is preserved; Harmonia
adds expressions, `comp:*` directives, reusable components, and localized messages. This guide is
the concise syntax reference. See [grammar](grammar.md) for the full language contract,
[components](components.md) for component authoring and typed views, and
[escaping and security](security.md) for output-safety details.

## Quick start

```html
<h1 comp:text="${user.name}">User name</h1>
<ul>
  <li comp:each="item : ${items}" comp:text="${item}">Item</li>
</ul>
<a comp:attr-href="@{profileUrl}">Profile</a>
```

Expressions read values from the current render scope. A framework adapter or caller supplies
those values through the render context; templates do not fetch application data themselves.
Unrecognized ordinary HTML remains unchanged.

## Expression forms

| Form | Purpose | Example |
|---|---|---|
| `${...}` | Evaluate a value | `${user.name}` |
| `@{...}` | Construct and validate a URL | `@{profileUrl}` |
| `#{key}` | Resolve a localized message | `#{account.title}` |
| `#{key(args...)}` | Resolve a message with expression arguments | `#{account.welcome(${user.name})}` |

`${...}` supports `null`, booleans, numbers, quoted strings, variables, property access, indexing,
and eligible method calls. Arrays, lists, maps, and character sequences support indexing. Model
property and method access uses generated accessors; only methods explicitly marked
`@TemplateCallable` can be called from an expression.

Operators, from highest to lowest precedence:

| Operators | Meaning |
|---|---|
| `.`, `[]`, `()` | Property access, indexing, method call |
| `not`, unary `-` | Logical negation, numeric negation |
| `+` | Numeric addition or string concatenation |
| `==`, `!=`, `<`, `<=`, `>`, `>=` | Comparisons |
| `and` | Short-circuit logical AND |
| `or` | Short-circuit logical OR |
| `left ?: fallback` | Use `fallback` only when `left` is `null` | `${user.nickname ?: user.name}` |
| `condition ? whenTrue : whenFalse` | Choose a value based on the condition's truthiness | `${user.admin ? 'Admin' : 'Member'}` |

Parentheses group expressions. `+` is left-associative: `${1 + 2 + ' items'}` produces `3 items`,
while `${'items: ' + 1 + 2}` produces `items: 12`. Numeric comparisons use numeric value, so
`${1 == 1.0}` is true. Other equality uses object equality without converting numbers to strings.

In text, a `<` that cannot start markup (not followed by a letter, `/`, `!` or `?`) is plain text, and
the content of a `${...}` or `#{...}` is never scanned for markup, so `<p>${a<b}</p>` works. An
unclosed `${` is scanned as ordinary text.

Truthiness treats `null`, `false`, empty strings, and empty collections, maps, or arrays as false;
other values are true. Elvis (`left ?: fallback`) checks only whether `left` is `null`: for example,
`${false ?: 'fallback'}` evaluates to `false`. The conditional expression checks truthiness and
returns the value after `?` when true, or after `:` when false. Both forms evaluate only the
selected result; `and` and `or` also short-circuit.

### Built-in members of arrays, lists, maps, and text

JDK types have no generated accessors, so Harmonia supports a fixed set of read-only members on them.
Any other method on these types is not available; use a `@TemplateCallable` method on your own model.

| Type | Supported | Example |
|---|---|---|
| Array, `List` | `[index]` (out of range is unresolved), `comp:each` | `${items[0].name}` |
| `Collection` (`List`, `Set`) | `size()`, `isEmpty()`, `contains(value)`, truthiness (empty is false) | `${items.contains('a')}` |
| `CharSequence` (`String`) | `length` (property), `size()`, `[index]` (one-character string) | `${name.length}` |
| `Map` | `[key]`, `.key` (when the key is a name), `size()`, `isEmpty()`, `get(key)`, `containsKey(key)`, `containsValue(value)`, `keySet()`, `values()` | `${prices.containsKey('a')}` |
| `Map.Entry` (one element of a map loop) | `key`, `value` | `${e.key}=${e.value}` |

Looping over a map with `comp:each` yields its entries, in the map's iteration order:

```html
<p comp:each="e, st : ${prices}">${st.index}: ${e.key} = ${e.value}</p>
<li comp:each="v : ${prices.values()}">${v}</li>
```

On a typed `Map<K, V>`, `e` is a `Map.Entry<K, V>`, `keySet()` is a `Set<K>`, `values()` is a
`Collection<V>`, and `get(key)` is a `V`. Validation checks the type of the argument of `get` and
`containsKey` against `K`, and of `containsValue` against `V`. A raw `Map` stays dynamic.

`get`, `containsKey`, `containsValue`, `contains`, and `[key]` compare numbers by value, like `==`: `${counts.get(3)}` finds
an `Integer` key `3` even though the literal `3` is a decimal number. `get` returns `null` when the key
is absent, whereas `[key]` and `.key` are unresolved. These members only read: there is no `put` or
`remove`. `m[1]` on a `Map<Integer, V>` does not yet apply the numeric comparison.

### Nested and parameterized types

Validation follows type arguments at every level. With `groups` a `Map<String, List<Product>>`, each
`e.value` is a `List<Product>`, and `groups.get('a')[0]` is a `Product`:

```html
<section comp:each="e : ${groups}">
  <h2>${e.key}</h2>
  <p comp:each="p : ${e.value}">${p.name}</p>
</section>
```

The same holds for your own generic types. On a `Page<Product>` whose class declares `List<T> items()`
and `T first()`, `page.items` is a `List<Product>` and `page.first.name` is checked against `Product`,
whatever the name of the type parameter. A raw or wildcard use, `Ranked` or `Ranked<?>`, reads `T` as its
declared bound (`Ranked<T extends Product>` gives `Product`); with no bound it stays dynamic.

Type-use annotations such as `List<@NonNull Product>` are ignored. A signature given by hand, in a
`ParameterContract` for example, may use the simple names of `java.lang` types and of the `java.util`
collections: `Map<String, List<example.Product>>`.

## Directives

Directives use the `comp:` prefix and are written on ordinary HTML elements.

| Directive | Behavior |
|---|---|
| `comp:text` | Replace the element's contents with escaped expression output |
| `comp:utext` | Replace contents with unescaped output; use only for trusted, application-sanitized markup |
| `comp:if` / `comp:unless` | Render the element when an expression is true / false |
| `comp:each` | Repeat the element for each value in an iterable |
| `comp:with` | Add local variables for the element and its descendants |
| `comp:attr-NAME` | Set or remove an HTML attribute |
| `comp:class-NAME` | Add the named class when the expression is true |
| `comp:switch` / `comp:case` | Render the first matching direct child case |
| `comp:raw` | Preserve the element's subtree without Harmonia processing |
| `<comp:block>` | Element that renders only its content, with no tag; accepts `each`, `with`, `if`, `unless`, `switch`, `case` |

### Order of directives on one element

When one element carries several directives, they apply in a fixed order, whatever the order of the
attributes in the HTML:

1. `comp:each`: runs first and defines the loop variables, once per iteration.
2. `comp:with`: runs for each iteration and can use the loop variables.
3. `comp:if` / `comp:unless`: run last and can use the loop and `comp:with` variables.
4. The content: `comp:text`, `comp:utext`, attributes, children, or the switch selection.

So `comp:each` cannot use a variable defined by `comp:with` on the same element. To define a variable
before a loop, put `comp:with` on a parent element or on a `<comp:block>`:

```html
<comp:block comp:with="orders=${store.orders}">
  <li comp:each="o : ${orders}" comp:with="n=${o.number}" comp:if="${n != null}">${n}</li>
</comp:block>
```

The bindings of one `comp:with` are evaluated from left to right, and each one sees the ones before it, so
`comp:with="a=${x}, b=${a}"` gives `b` the value of `x`, not the outer `a`. When a name is repeated, the
last binding wins. The static type checks follow the same order.

Example of local bindings and conditional attributes:

```html
<div comp:with="label=${'Score'}, passed=${score >= threshold}">
  <span comp:text="${label}">Label</span>
  <span comp:class-success="${passed}"
        comp:attr-data-score="${score}"
        comp:text="${score}">0</span>
</div>
```

Loop syntax is `variable : ${values}` or `variable,state : ${values}`. The state variable
defaults to `variableState` and exposes `index` (zero-based), `count` (one-based), `first`,
`last`, `odd`, and `even`.

```html
<li comp:each="item,state : ${items}"
    comp:class-active="${state.first}"
    comp:text="${state.count + '. ' + item}">Item</li>
```

Switch cases are direct children; string values are quoted, and `*` is the default:

```html
<section comp:switch="${status}">
  <p comp:case="${'ready'}">Ready</p>
  <p comp:case="${'pending'}">Pending</p>
  <p comp:case="*">Unknown status</p>
</section>
```

`<comp:block comp:switch="${true}">` gives an if / else-if / else chain without a wrapping element;
see the grammar for details. `comp:if` and `comp:unless` on one element are combined with AND, and
repeating the same directive on an element is an error.

The selector runs once. Cases use expression equality, render in first-match order, and do not
fall through. At most one default case is allowed. Directives execute in this order:
`comp:each`, `comp:with`, `comp:if` / `comp:unless`, then switch selection.

## Java annotations

Harmonia's Java annotations are compile-time declarations. The annotation processor uses them to
generate component metadata and direct model accessors; they are not runtime dependency-injection
or rendering annotations.

| Annotation | What it does | When to use it |
|---|---|---|
| `@Component` | Registers a Java type as a reusable template component, with a stable template-visible name and template path. | Put it on each component model type that you want to invoke with `<comp:NAME>`. |
| `@Parameter` | Declares a component input and its required/default-value contract. | Put it on each component field, method, constructor parameter, or record component that should be available as a component input. |
| `@TemplateCallable` | Allows an otherwise eligible instance method to be called from template expressions. | Put it on a safe, side-effect-free method when a template needs a computed value or formatting operation that property access cannot provide. |
| `@TemplateEntryPoint` | Declares the root model schema for a full template, enabling static validation of that view's expressions. | Put it on a public record or type when you want build-time checks for a full view, not just component templates. |
| `@HarmoniaNativeAccess` | Requests generated direct accessors for explicitly listed model types that are not otherwise reachable from component parameters or entry-point models. | Use it for otherwise-unreferenced model types needed by a GraalVM Native Image build; usually omit it on a regular JVM build. |

All five annotations are optional except where the corresponding capability is needed. For example,
a component needs `@Component` to be registered, while a full view without `@TemplateEntryPoint`
can still render but its root expressions cannot receive complete static type checking. Add
`@HarmoniaNativeAccess` only when a model type is otherwise unreachable to accessor generation.

### Component and parameter annotations

Declare a component with `@Component`. `@Parameter` names default to the annotated member's name;
use `name` when the template-facing parameter name should differ. Required parameters must be
provided by the caller. To make a parameter optional, set `required = false`; use `hasDefault` and
`defaultValue` to define its literal fallback.

```java
@Component(name = "content-panel", template = "components/content-panel.html")
public record ContentPanel(
    @Parameter String title,
    @Parameter(required = false, hasDefault = true, defaultValue = "") String eyebrow) {
}
```

Here `title` is required, and `eyebrow` defaults to the empty string.

### Callable methods

Template calls are restricted to methods marked `@TemplateCallable`; use this annotation only for
methods that are safe and side-effect-free to execute while rendering. It does not make arbitrary
Java methods available, and it does not allow static, mutating, `void`, non-public, or inherited
`Object` methods.

```java
public record Greeting(String name) {
    @TemplateCallable
    public String message() {
        return "Hello, " + name;
    }
}
```

The template can call `${greeting.message()}`. Prefer ordinary property access for simple model
data; expose a callable when the template genuinely needs a deliberate computation.

### Full-view and native-image annotations

Static expression validation runs during registry generation. Use `@TemplateEntryPoint` to
give it the static root-variable and model-member types for a full view, so it can check those
expressions rather than classify them as dynamic due to missing type information. A view can still
render without this annotation; its root expressions simply lack that complete static contract.
The annotation supplies build-time schema only; it does not instantiate the model or change how it
is passed to rendering.

```java
@TemplateEntryPoint(template = "views/store.html")
public record StoreView(User user, List<Product> products) {
}
```

`@HarmoniaNativeAccess` is specifically for native-image accessor generation. Normally, component
parameter and entry-point model types are discovered automatically. Use this annotation only for
additional types that templates need but that are not reachable through those declarations:

```java
@HarmoniaNativeAccess({SearchResult.class})
final class TemplateAccessConfiguration {
}
```

It does not register template roots or make a type a component; use `@Component`,
`@Parameter`, or `@TemplateEntryPoint` for those separate purposes.

## Components and slots

Invoke it using `<comp:NAME>` and named attributes. Component, slot, and fill elements must have
explicit closing tags, even when empty.

```html
<comp:content-panel title="Orders" eyebrow="Recent">
  <comp:fill slot="actions">
    <a href="/orders">View all</a>
  </comp:fill>
  <p>Panel body content</p>
</comp:content-panel>
```

The linked [`ContentPanel` declaration](../samples/spring-components-library/src/main/java/dev/harmonia/samples/components/ContentPanel.java)
requires `title` and defaults the optional `eyebrow` to an empty string. Its
[template](../samples/spring-components-library/src/main/resources/components/content-panel.html)
declares `actions` and `default` slots, each with fallback content. Supplied fills replace
fallbacks. Unmarked child content fills the `default` slot when it exists; otherwise it becomes
implicit `children`.

Unknown or duplicate parameters and slots, missing required inputs, invalid component structure,
and component cycles are reported during build-time registry generation.

## Output safety and URLs

`comp:text`, interpolated values, attribute values, and localized messages receive contextual HTML
escaping. `comp:utext` does not escape; pass it only markup that the application has sanitized for
the intended context.

Use `@{...}` in URL attributes, or with `comp:attr-href`:

```html
<a href="@{profileUrl}">Profile</a>
<a comp:attr-href="@{destination}">Open</a>
```

URL validation occurs before HTML attribute escaping. Unsafe `javascript:`, `data:`, `vbscript:`,
and control-character URLs render as `#`.

## Validation and diagnostics

Registry generation checks template syntax, component contracts, and—when static types are
available—variables, members, indexes, calls, operators, and component arguments. A result can be
valid, invalid, or dynamic; dynamic means the available type information is incomplete, not that
the expression is rejected. Diagnostics include a stable code, resource path, and source location.
See the [validation guide](validation.md) for validation stages and the diagnostic catalog.

## Further reference

- [Technical walkthrough: build pipeline, runtime, classes, and diagrams](technical-reference.md)
- [Template walkthrough: what each class does for one `comp:each` loop over a map](template-walkthrough.md)
- [Runnable syntax showcase](../samples/spring-components-library/src/main/resources/views/syntax.html)
- [Grammar and compatibility contract](grammar.md)
- [Component and typed-view authoring](components.md)
- [Escaping and security](security.md)
- [Validation and diagnostics](validation.md)
