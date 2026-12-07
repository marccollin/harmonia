import org.gradle.api.tasks.compile.JavaCompile

plugins {
    `java-library`
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.remove("-Xlint:all")
    options.compilerArgs.add("-Xlint:all,-processing")
}

dependencies {
    api(project(":harmonia-core"))
    implementation(platform(libs.micronaut.bom))
    implementation(libs.micronaut.context)
    implementation(libs.micronaut.http.server)
    implementation(libs.micronaut.views.core)
    annotationProcessor(platform(libs.micronaut.bom))
    annotationProcessor(libs.micronaut.inject.java)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
    testImplementation(libs.micronaut.test.junit5)
}
