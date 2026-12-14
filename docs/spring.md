# Spring Boot

Add `harmonia-spring-boot-starter` and expose the generated registry as a Spring bean. The build
publishes it as a `ComponentRegistryProvider` service:

```java
@Bean
ComponentRegistry generatedApplicationRegistry() {
  return ServiceLoader.load(ComponentRegistryProvider.class)
      .findFirst()
      .orElseThrow(() -> new IllegalStateException("No generated Harmonia registry found"))
      .registry();
}
```

See [Getting started](getting-started.md) for a complete walkthrough.

The starter conditionally creates the framework-neutral engine, view resolver, and isolated
component renderer. Development mode invalidates changed template digests and disables compiled
template caching. Production unresolved-value policy must be selected explicitly.

The Spring MVC view resolver maps short view names to registered classpath templates. By default,
`return "home"` resolves `classpath:/templates/home.html`. Configure a different prefix with:

```properties
spring.harmonia.prefix=classpath:/my-templates/
```

The configured directory must be included among the templates discovered and validated at build
time. With the Gradle plugin's default `src/main/resources` template root, both
`src/main/resources/templates/` and `src/main/resources/my-templates/` are discovered. A view name
already ending in `.html` is treated as an explicit registry path and is passed through unchanged.
Direct calls to `TemplateEngine.renderTemplate` also continue to use exact registry paths.

Spring's standard `MessageSource` is exposed to Harmonia automatically. Put localized bundles in
the normal Spring Boot locations, then use `#{...}` in templates:

```properties
# messages.properties
dashboard.welcome=Bienvenue {0}
```

```html
<h1 comp:text="#{dashboard.title}">Dashboard</h1>
<p>#{dashboard.welcome(${user.name})}</p>
```

The view resolver uses the request locale. When rendering directly through `TemplateEngine`, attach
both the locale and injected `MessageResolver` to the context:

```java
RenderContext.strict(model)
    .withLocale(locale)
    .withMessageResolver(messageResolver);
```

Spring AOT receives exact template resource hints from the direct registry. Normal component-domain
accessors are generated and need no reflection configuration. See [native image](native-image.md)
for the explicit fallback boundary.

For static expression validation of full views, declare a public framework-neutral model:

```java
@TemplateEntryPoint(template = "views/dashboard.html")
public record DashboardView(User user, List<Order> orders) {
}
```

The generated registry carries the same entry-point and static-type contracts used by the Quarkus
and Micronaut integrations. No Spring controller scanning or application execution is performed.
