import org.gradle.api.tasks.compile.JavaCompile

plugins {
    `java-library`
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.remove("-Xlint:all")
    options.compilerArgs.add("-Xlint:all,-classfile")
}

dependencies {
    api(project(":harmonia-core"))
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(libs.quarkus.arc)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
