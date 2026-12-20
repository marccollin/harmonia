# Template walkthrough: following one loop through Harmonia

This page follows one small template through the build and the runtime, to show what each class does
and why. For the full architecture, see the [technical reference](technical-reference.md).

## The example

A page shows the stock of each product. The view receives a `Map<Product, Stock>`:

```java
public record Product(String name) {}
public record Stock(int quantity) {}

@TemplateEntryPoint(template = "views/stock.html")
public record StockPage(Map<Product, Stock> stockByProduct) {}
```

```html
<tr comp:each="e : ${stockByProduct}">
  <td comp:text="${e.key.name}"></td>       <!-- Product -->
  <td comp:text="${e.value.quantity}"></td> <!-- Stock -->
</tr>
```

Looping over a `Map` gives one `Map.Entry` per pair, in the map's iteration order. `e.key` is the
`Product` and `e.value` is the `Stock`.

## Who does what

| Class | Role | When |
|---|---|---|
| `HarmoniaProcessor`, `AccessorGenerator` | Generate a `ModelAccessor` for `Product` and `Stock`, so their properties are read without reflection | Build (`compileJava`) |
| `HtmlTemplateParser`, `ExpressionParser` | Turn the HTML into an AST with source positions, and each `${...}` into an `Expression` tree | Build, and at runtime when the template is loaded |
| `TemplateTypeValidator` | Walks the template and gives each variable a type: `e` is a `Map.Entry<Product,Stock>`. It also gives the root types to `CompiledProgramGenerator` | Build |
| `ExpressionTypeValidator`, `TypeSystem` | Check each expression against those types: `e.key.name` is a `String`, `e.key.nmae` is an error | Build |
| `RenderProgramCompiler`, `PreparedPrograms` | Turn the AST into a flat list of render instructions and prepare the directives (`comp:each` item name, `comp:text` expression) once | Engine start |
| `CompiledProgramGenerator` | Generate a Java class for the template, with direct calls such as `product.name()` where the type is known; see [compiled templates](compiled-templates.md) | Build |
| `RenderProgramExecutor` | Runs the instructions: writes text and tags, applies `comp:each`, `comp:if`, `comp:text` | Runtime, interpreted mode |
| `CompiledRuntime` | Helpers called by the generated class: loops, property caches, fallback to the interpreter | Runtime, compiled mode |
| `IterationSupport` | Turns what `comp:each` iterates (list, set, array, string, map) into a list; a map becomes its entries | Runtime |
| `RenderFrame` | The variables in scope: context variables, plus one layer per loop (`e` and its state, built only when read) | Runtime |
| `ValueResolver` | Evaluates a directive's expression and applies the policy for unresolved values | Runtime |
| `ExpressionEvaluator` | Evaluates an expression against the frame: variables, `.key`, `.name`, indexes, method calls | Runtime |
| `Escapers` | HTML-escapes the value written by `comp:text` | Runtime |
| `ComponentRenderer` | Renders a component call such as `<comp:stock-badge>`; not involved in the loop above | Runtime |

## 1. Build: types are checked before anything runs

1. The processor sees `Product` and `Stock` through the entry point's `stockByProduct` property and generates accessors with direct
   calls such as `product.name()`. It also records, for the build only, which Java member reads each property (`name()`), so
   that compiled renderers can make the same call.
2. `TemplateTypeValidator` reaches `comp:each="e : ${stockByProduct}"`. `TypeSystem.iterationElement`
   maps a `Map<K,V>` to `Map.Entry<K,V>`, so `e` is a `Map.Entry<Product,Stock>`.
3. `ExpressionTypeValidator` checks `e.key.name`: `key` of a `Map.Entry<K,V>` is `K` (`Product`), then
   `name` is a member of `Product`. A misspelled member or a wrong type is reported as a diagnostic and
   fails the build.

A raw `Map` (no type arguments) is not rejected: its expressions stay dynamic and are checked at runtime.

## 2. Runtime, interpreted mode

```mermaid
sequenceDiagram
    participant X as RenderProgramExecutor
    participant V as ValueResolver
    participant I as IterationSupport
    participant F as RenderFrame
    participant E as ExpressionEvaluator
    participant S as Escapers

    X->>V: value of ${stockByProduct}
    V->>E: evaluateValueForRendering
    E-->>V: the Map
    X->>I: iterable(map)
    I-->>X: list of Map.Entry
    loop each entry
        X->>F: set e = entry
        X->>V: value of ${e.key.name}
        V->>E: evaluateValueForRendering
        E->>F: look up e
        E->>E: read(entry, "key") then read(product, "name")
        E-->>V: "Apple"
        X->>S: appendText("Apple")
    end
```

Step by step:

1. `RenderProgramExecutor.renderElement` sees the `comp:each` directive. It asks `ValueResolver` for
   `${stockByProduct}`, which asks `ExpressionEvaluator` to look the variable up in the `RenderFrame`.
2. `IterationSupport.iterable` converts the `Map` to a list of its entries.
3. The executor pushes a loop scope on the frame and, for each entry, sets `e` and its position, then
   renders the `<tr>` again. The loop state (`eState.index`, `count`, `first`, ...) is only built when an
   expression reads it.
4. For `comp:text="${e.key.name}"`, the evaluator reads the variable `e`, then `key`, then `name`:
   - `e` comes from the frame.
   - `.key` has no parentheses, so it is a property read (`read`). On a `Map.Entry` it returns
     `getKey()`.
   - `.name` on a `Product` has no hand-written rule: the evaluator finds the generated accessor for
     `Product` (cached per class) and asks it for the `name` property.
5. `Escapers.appendText` escapes the value, so `Fish & Chips` is written as `Fish &amp; Chips`.
6. If any step cannot be resolved (for example a `null` key), `ValueResolver` applies the context's policy:
   throw, empty, log, or keep the original expression.

Why `${m.containsKey('a')}` takes another route: it has parentheses, so the evaluator treats it as a
method call (`call`) and uses a rule written by hand for `Map`. JDK types have no generated accessor.
The comment at the top of `ExpressionEvaluator` lists the rules.

## 3. Runtime, compiled mode

When the build generated a renderer for the template, the engine runs it instead of
`RenderProgramExecutor`. The generated Java does the same work with straight-line code:

- the loop is a Java `for` over `rt.iterable(...)`, which calls `IterationSupport`. The loop state is only
  created for each entry when the generated code reads it; here it does not;
- `e.key.name` becomes chained property reads. The build knows that `e` is a `Map.Entry<Product,Stock>`,
  so `e.key` is a `Product`:
  - `.key` is read by the generic path, `rt.read(...)`: `Map.Entry` has no generated accessor, so
    `ExpressionEvaluator.readProperty` applies its `readSpecial` rule;
  - `.name` is a direct call to `Product.name()`, guarded by a check of the exact class:

    ```java
    Object t0 = rt.read(p0, v0);                          // e.key
    if (t0 == F) return F;
    Object t1 = t0 != null && t0.getClass() == example.Product.class
            ? (Object) ((example.Product) t0).name()      // typed read
            : rt.read(p1, t0);                            // anything else: the accessor path
    ```

    A `null` key, a subclass of `Product` or any other value takes the accessor path, as in interpreted mode,
    because generated accessors are found by exact class. The output is therefore always the same. On that
    path each read site caches the accessor of the last class it saw;
- the text is escaped with `Escapers`, as above.

When something cannot be compiled (a method call, an index) or a value is unresolved, the generated code
asks the same `ExpressionEvaluator` to evaluate that expression, so the output and the error policy are
identical to interpreted mode. See [compiled templates](compiled-templates.md).

## 4. Where `ComponentRenderer` comes in

The loop above has no component. Change the second cell to a component call:

```html
<tr comp:each="e : ${stockByProduct}">
  <td comp:text="${e.key.name}"></td>
  <td><comp:stock-badge quantity="${e.value.quantity}"></comp:stock-badge></td>
</tr>
```

At the `<comp:stock-badge>` element, `RenderProgramExecutor` hands over to `ComponentRenderer.renderCall`:

1. it finds the component contract named `stock-badge` and its template. This lookup, the parameter names and
   the slots of the call are computed at the first render of the call site and then reused;
2. it evaluates `quantity="${e.value.quantity}"` in the caller's frame, so `e` is still visible;
3. it checks the parameters against the contract (type, required, defaults);
4. it renders the component's own program with a new frame that holds its parameters.

Inside the component, `${quantity}` is a parameter. The loop variable `e` belongs to the caller's loop
scope and is not visible there: the component only receives what the caller passes as parameters.

In compiled mode, when `stock-badge` belongs to the same build, the caller's renderer can call the
component's renderer directly instead: the build has already checked the call against the contract, so
it passes the value of `quantity` as a Java argument, and the component's renderer builds a frame only
if part of its body needs one. The engine links such a call when it starts, only to the renderer and contract the caller was
built for; otherwise the call goes through `ComponentRenderer` as above. See
[direct component calls](compiled-templates.md#direct-component-calls).
