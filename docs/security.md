# Escaping and security

`comp:text` is the default safe output operation. It escapes text metacharacters; attribute output
also escapes its active quote. URLs are checked before attribute escaping, so an attacker cannot
turn `javascript:` or a control-character URL into a link by encoding markup.

```html
<span comp:text="${message}"></span>
<a comp:attr-href="@{destination}">Open</a>
```

`comp:utext` is intentionally different:

```html
<article comp:utext="${sanitizedHtml}"></article>
```

It writes markup unescaped. Supply only markup sanitized by the application for the intended
context; Harmonia cannot establish that it is safe. Do not use it for request data.

Expression access is allow-listed by generated `ModelAccessor` code. Public fields, record
components, bean getters, supported indexing, and explicitly annotated `@TemplateCallable`
methods can be generated. Static, `void`, non-public, inherited/overridden `Object`, and
conventional mutator-named methods are rejected. `@TemplateCallable` methods must remain
side-effect-free. There is no reflective fallback on JVM or native image.

Diagnostics report stable codes, resource paths, and locations. They deliberately omit rendering
values, parameter values, and secrets. Use `LOG` unresolved-value policy only with its redacted
diagnostic sink; development normally uses `THROW`.
