# Migrating from Thymeleaf

Harmonia uses familiar natural-HTML terminology, but it is **not** Thymeleaf-template compatible.
Migrate and test each template; do not expect dialects, processors, Spring EL, fragments, or
inline JavaScript expressions to work unchanged.

| Thymeleaf intent | Harmonia |
|---|---|
| `th:text` | `comp:text="${value}"` |
| `th:utext` | `comp:utext="${sanitizedHtml}"` |
| `th:if` / `th:unless` | `comp:if` / `comp:unless` |
| `th:each` | `comp:each="item,state : ${items}"` |
| `th:attr` / `th:classappend` | `comp:attr-NAME` / `comp:class-NAME` |
| fragment inclusion | typed `<comp:name>...</comp:name>` component |

Move reusable fragments into `@Component` classes and `comp:slot`/`comp:fill` templates. Replace
host expression-language calls with the v1 grammar and generated, eligible accessors. Form controls
remain ordinary HTML or Harmonia's framework-neutral form components; request binding stays in the
host application.

Replace self-closing component syntax with explicit closing tags. Review every `th:utext` equivalent:
Harmonia `comp:utext` accepts application-sanitized markup only. Run Gradle validation after each
migrated module to find unknown parameters, slots, components, and cycles.
