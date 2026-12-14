# Getting started (Spring Boot + Gradle)

This guide takes an empty Spring Boot web project to a rendered Harmonia component. Maven users
follow the same steps with the [Maven guide](maven.md) for the build configuration. Quarkus and
Micronaut users start with their own guides ([Quarkus](quarkus.md), [Micronaut](micronaut.md)).

## 1. Add the build configuration

```kotlin
plugins {
    java
    id("org.springframework.boot") version "3.5.5"
    id("io.github.marccollin.harmonia") version "0.2.0"
}

dependencies {
    implementation(platform("org.springframework.boot:spring-boot-dependencies:3.5.5"))
    implementation(platform("io.github.marccollin:harmonia-bom:0.2.0"))
    annotationProcessor(platform("io.github.marccollin:harmonia-bom:0.2.0"))
    implementation("io.github.marccollin:harmonia-api")
    implementation("io.github.marccollin:harmonia-spring-boot-starter")
    annotationProcessor("io.github.marccollin:harmonia-processor")
    implementation("org.springframework.boot:spring-boot-starter-web")
}
```

The `annotationProcessor` configuration does not inherit platforms from `implementation`, so the
BOM is declared on both. No `harmonia { }` block is needed: `moduleId` defaults to `group:name` and templates are read from
`src/main/resources`.

## 2. Declare a component

```java
package com.example;

import dev.harmonia.api.Component;
import dev.harmonia.api.Parameter;

@Component(name = "greeting-card", template = "components/greeting-card.html")
public record GreetingCard(@Parameter String name) {
}
```

`src/main/resources/components/greeting-card.html`:

```html
<section class="card">
  <h2>Hello <span comp:text="${name}">visitor</span></h2>
  <comp:slot name="default">Welcome!</comp:slot>
</section>
```

## 3. Use it in a page

`src/main/resources/templates/home.html`:

```html
<comp:greeting-card name="Ada">
  <p>Thanks for trying Harmonia.</p>
</comp:greeting-card>
```

## 4. Expose the generated registry and render

The build generates a registry for your module and publishes it as a `ComponentRegistryProvider`
service. Expose it as a Spring bean; the starter creates the engine and the MVC view resolver from it:

```java
package com.example;

import dev.harmonia.api.registry.ComponentRegistry;
import dev.harmonia.api.registry.ComponentRegistryProvider;
import java.util.ServiceLoader;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.stereotype.Controller;
import org.springframework.web.bind.annotation.GetMapping;

@SpringBootApplication
public class App {
    public static void main(String[] args) {
        SpringApplication.run(App.class, args);
    }

    @Bean
    ComponentRegistry harmoniaRegistry() {
        return ServiceLoader.load(ComponentRegistryProvider.class)
                .findFirst()
                .orElseThrow(() -> new IllegalStateException("No generated Harmonia registry found"))
                .registry();
    }

    @Controller
    static class HomeController {
        @GetMapping("/")
        String home() {
            return "home"; // resolves classpath:/templates/home.html
        }
    }
}
```

Run `./gradlew bootRun` and open <http://localhost:8080/>.

## What the build checks

`./gradlew build` validates every template. A typo in a component name, an unknown parameter or
slot, a missing required parameter, or a wrong property on a typed model fails the build with the
template location. Try changing `name="Ada"` to `nom="Ada"` to see the error.

## Next steps

- [Components, parameters and slots](components.md)
- [Typed models and validation](validation.md)
- [Template reference](reference.md)
- [Spring Boot options](spring.md), including messages and the unresolved-value policy
- A complete application: [`samples/spring-components`](../samples/spring-components)
- Coming from Thymeleaf: [migration guide](thymeleaf-migration.md)
