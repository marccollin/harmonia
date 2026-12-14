plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-core"))
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.autoconfigure)
    // The web stacks are optional so a reactive application is not detected as a servlet one.
    compileOnly(libs.spring.webmvc)
    compileOnly(libs.spring.webflux)
    compileOnly(libs.reactor.core)
    compileOnly(libs.jakarta.servlet.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
    testImplementation(libs.spring.boot.test)
    testImplementation(libs.spring.webmvc)
    testImplementation(libs.spring.webflux)
    testImplementation(libs.reactor.core)
    testImplementation(libs.reactor.test)
    testImplementation(libs.jakarta.servlet.api)
}
