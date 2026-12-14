# Components and composition

Declare a component with a stable name and a template path. Parameters are named, typed contracts;
the annotation processor generates direct accessors rather than reflective access.

```java
@Component(name = "customer-card", template = "components/customer-card.html")
public final class CustomerCard {
  @Parameter(name = "customer") Customer customer;
  @Parameter(name = "title", required = false, hasDefault = true, defaultValue = "Customer") String title;
}
```

Invoke it with an explicit closing tag:

```html
<comp:customer-card customer="${customer}" title="Account">
  <comp:fill slot="actions"><a href="/edit">Edit</a></comp:fill>
</comp:customer-card>
```

A component declares an insertion point with
`<comp:slot name="actions">Default actions</comp:slot>`. A supplied `comp:fill` replaces its
fallback. Unknown, duplicate, or missing required parameters and slots are build-time errors.
An optional parameter without a literal default is supplied as `null`, so `${parameter}` is
resolved (and renders as empty text) even under strict unresolved-value handling.

Accessors are generated recursively for model types reached through component parameters,
arrays, collection generic arguments, wildcard bounds, and eligible member return values. This
allows expressions such as `${customers[0].address.street}` without reflective access.

The same processor model also publishes immutable static type contracts for expression validation. Consequently component
templates need no duplicate type declaration: `@Parameter Product product` makes `product` a
complete typed root. `${product.name}` is proven at build time, while `${product.name2}` fails with
`UNKNOWN_MEMBER`. `Object`, raw collections, and maps with `Object` values remain dynamic rather
than producing speculative errors.

Only methods marked `@TemplateCallable` are callable from expressions. Static expression validation and runtime use the
same name, arity, assignability, and ambiguity rules for overload selection.

## Typed full views

Full views declare their root schema with a framework-neutral public model:

```java
@TemplateEntryPoint(template = "views/store.html")
public record StoreViewModel(User user, List<Product> products) {
}
```

Record components and eligible property getters become root variables in the static contract used
by expression validation. Static expression validation runs during registry generation; without this annotation, a view can
still render, but expressions rooted in its model lack complete static types and may be classified
as dynamic. The annotation adds build-time metadata only; it does not instantiate the model or
change how values enter `RenderContext`.

Unmarked children fill a declared default slot. If no default slot is declared, they are made
available as the component's implicit `children`; this rule prevents an implicit child from
silently competing with an explicit default fill.

### Optional and required slots

Slots are optional by default and may have fallback content. A component marks a slot as required
with `required="true"`; a required slot cannot have fallback content, and omitting its fill is an
error.

```html
<comp:slot name="header">Default header</comp:slot>      <!-- optional, with fallback -->
<comp:slot name="footer"></comp:slot>                    <!-- optional, empty if omitted -->
<comp:slot name="title" required="true"></comp:slot>     <!-- required -->
```

### Forwarding a slot to a child component

A component can pass a slot it received to a child by declaring `comp:slot` inside a `comp:fill`:

```html
<comp:card>
  <comp:fill slot="header"><comp:slot name="header"></comp:slot></comp:fill>
  <comp:fill slot="default"><comp:slot name="default"></comp:slot></comp:fill>
</comp:card>
```

The forwarded slot is declared by the enclosing component. If the caller supplied no content for
it, the child's own fallback applies. If the forwarding slot has fallback content of its own, that
content is used instead.

When the child slot is `required="true"`, the forwarding slot must be required too; otherwise the
build fails, because the child could be left without content at render time.

## Isolated rendering

Use the same generated application registry for pages and fragments:

```java
engine.renderComponent("customer-card", parameters, slots, context, output);
```

For identical effective inputs, isolated output is the output the component contributes when
embedded in a page. Rendering is synchronous and streams to the supplied `Appendable`.
