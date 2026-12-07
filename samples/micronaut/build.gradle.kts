import org.gradle.api.tasks.compile.JavaCompile

plugins {
    application
}

dependencies {
    implementation(project(":harmonia-micronaut"))
    implementation(platform(libs.micronaut.bom))
    implementation(libs.micronaut.http.server.netty)
    implementation(libs.micronaut.jackson.databind)
    runtimeOnly("ch.qos.logback:logback-classic")
    annotationProcessor(platform(libs.micronaut.bom))
    annotationProcessor(libs.micronaut.inject.java)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.remove("-Xlint:all")
    options.compilerArgs.add("-Xlint:all,-processing")
}

application {
    mainClass = "dev.harmonia.samples.micronaut.MicronautSample"
}
