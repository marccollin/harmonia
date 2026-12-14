plugins {
    `java-library`
}

// Only the WebFlux starter is on the classpath, so Spring Boot must detect a reactive application.
dependencies {
    testImplementation(project(":harmonia-spring-boot-starter"))
    testImplementation(project(":harmonia-testkit"))
    testImplementation(platform(libs.spring.boot.bom))
    testImplementation(libs.spring.boot.test)
    testImplementation(libs.spring.boot.webflux)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
