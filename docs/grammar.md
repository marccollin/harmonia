# Harmonia grammar (v1)

Harmonia templates are UTF-8, natural HTML documents or fragments. Ordinary HTML is preserved;
Harmonia recognizes `comp:` attributes/elements, `${...}` values, `@{...}` URLs, and
`#{...}` localized messages. A template
can therefore be read in an HTML editor, though prefixed component elements need not satisfy an
HTML conformance validator.

```html
<p comp:text="${profile.name + '!' }"></p>
<a href="@{profileUrl}">Profile</a>
<h1 comp:text="#{dashboard.title}">Dashboard</h1>
<p>#{dashboard.welcome(${profile.name})}</p>
<li comp:each="item,itemState : ${items}">
  <span comp:text="${itemState.count + '. ' + item}"></span>
</li>
```

`${...}` supports null/boolean/number/string literals, identifiers, property access, indexing,
method calls through generated accessors, `not`, unary `-`, `+`, comparisons, `and`, `or`,
Elvis `?:`, and ternary `? :`. Precedence, highest first, is postfix, unary, addition/concatenation,
comparison, `and`, `or`, Elvis, then ternary. Parentheses override it; logical operators and
ternary branches short-circuit.

`+` adds when both operands are numbers, using decimal arithmetic. Otherwise, it concatenates
their template string representations; null becomes an empty string. `+` is left-associative,
so `${1 + 2 + ' éléments'}` produces `3 éléments`, while `${'éléments : ' + 1 + 2}`
produces `éléments : 12`. Decimal output omits insignificant trailing zeros.

`==` and `!=` compare two numbers by numeric value, regardless of their Java numeric types or
decimal scale: `${1 == 1.0}` is `true`, and `${1 != 1.0}` is `false`. Other operands use
object equality; numbers are not coerced to strings, so `${1 == '1'}` is `false`.

```html
<span class="result" comp:text="${1 + 2 + ' éléments'}">3 éléments</span>
```

Validation follows these semantics, inferring a decimal result for numeric addition and
a string result for concatenation. `not`, `and`, `or`, and conditional expressions use runtime
truthiness rather than requiring boolean operands. Both potentially executable branches are
validated unless a literal condition selects one branch statically.

`@{...}` constructs a URL before the result receives normal HTML attribute escaping. Unsafe
`javascript:`, `data:`, `vbscript:` and control-character URLs render as `#`.

`#{key}` resolves a localized message using the `MessageResolver` and `Locale` carried by the
`RenderContext`. Arguments use ordinary Harmonia expressions:

```html
<p>#{orders.summary(${user.name}, ${orders.size()})}</p>
```

Message keys contain letters, digits, dots, underscores, and hyphens. Missing messages follow the
configured unresolved-value policy. Resolved messages receive the same contextual HTML escaping as
other values; `comp:utext` remains the explicit trust boundary for intentionally trusted markup.
Static expression validation checks the ordinary expressions inside message arguments but does not check message-key
existence or locale completeness.

## Switch and case

Use `comp:switch` to select the first matching direct child with `comp:case`:

```html
<section comp:switch="${status}">
  <p comp:case="${'ready'}">Ready</p>
  <p comp:case="${'pending'}">Pending</p>
  <p comp:case="*">Unknown status</p>
</section>
```

The selector is evaluated once, and cases use the same value equality as `==`. String literals
must be quoted; numeric and null cases are supported. Only the first match renders, with no
fall-through. Later case expressions and unselected case content are not evaluated at runtime.
The optional `*` default renders when no case matches, even if placed before other cases.
Only one default is allowed, and every case must be a direct child of its switch.

Ordinary children render in their original positions. Nested switches work independently.
`comp:each` and `comp:with` establish the switch scope before `comp:if` / `comp:unless` and
switch selection. A selected case's own condition may hide it without selecting another case.
Switch targets must be ordinary, non-void HTML elements or `comp:block`, and cannot also use `comp:text`, `comp:utext`, or
`comp:raw`. Static expression validation checks the selector, case expressions, and all branch bodies.

## Blocks

`<comp:block>` groups content without producing any element in the output. It accepts only
`comp:each`, `comp:with`, `comp:if`, `comp:unless`, `comp:switch` and `comp:case`; any other
attribute (parameters, `comp:text`, `comp:raw`, `comp:attr-*`, `comp:class-*`) is rejected. It is
not a component call, and `block` is therefore not available as a component name.

An if / else-if / else chain without a wrapping element:

```html
<comp:block comp:switch="${true}">
  <p comp:case="${score > 10}">High</p>
  <p comp:case="${score > 5}">Medium</p>
  <p comp:case="*">Low</p>
</comp:block>
```

## Natural HTML and components

Use explicit end tags for every Harmonia element, even when empty:

```html
<comp:customer-card profile="${profile}"></comp:customer-card>
```

`<comp:customer-card />` is rejected. The strict parser also rejects malformed nesting,
unterminated markup/expressions, and mismatched closing tags with a source location and stable
diagnostic code.

## Compatibility

This is grammar major version 1. Additive syntax may be introduced in a compatible minor release.
Removing syntax, changing precedence, or changing established evaluation semantics requires a
new major version and a migration guide. See the authoritative
[grammar contract](../specs/001-component-template-engine/contracts/grammar.md).
