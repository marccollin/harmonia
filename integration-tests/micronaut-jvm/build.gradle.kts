import org.gradle.api.tasks.compile.JavaCompile

plugins {
    `java-library`
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.remove("-Xlint:all")
    options.compilerArgs.add("-Xlint:all,-processing")
}

dependencies {
    testImplementation(project(":harmonia-micronaut"))
    testImplementation(project(":harmonia-testkit"))
    testImplementation(project(":integration-tests:conformance-fixtures"))
    testImplementation(platform(libs.micronaut.bom))
    testImplementation(libs.micronaut.http.server)
    testImplementation(libs.micronaut.http.server.netty)
    testImplementation(libs.micronaut.http.client)
    testImplementation(libs.micronaut.test.junit5)
    testImplementation(libs.micronaut.jackson.databind)
    testAnnotationProcessor(platform(libs.micronaut.bom))
    testAnnotationProcessor(libs.micronaut.inject.java)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
