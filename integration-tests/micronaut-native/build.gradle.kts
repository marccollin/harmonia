import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.JavaExec
import org.gradle.api.tasks.testing.Test

plugins {
    application
    alias(libs.plugins.graalvm.native)
}

tasks.withType<JavaCompile>().configureEach {
    options.compilerArgs.remove("-Xlint:all")
    options.compilerArgs.add("-Xlint:all,-processing")
}

dependencies {
    implementation(project(":harmonia-micronaut"))
    implementation(platform(libs.micronaut.bom))
    implementation(libs.micronaut.context)
    annotationProcessor(platform(libs.micronaut.bom))
    annotationProcessor(libs.micronaut.inject.java)
    testImplementation(project(":harmonia-testkit"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}

application {
    mainClass = "dev.harmonia.micronaut.MicronautNativeApplication"
}

val harmoniaNativeMetadata = layout.buildDirectory.file(
    "generated/resources/harmoniaNativeMetadata/META-INF/native-image/dev.harmonia/application/resource-config.json")
val harmoniaNativeMetadataDirectory = layout.buildDirectory.dir("generated/resources/harmoniaNativeMetadata")
val generateHarmoniaNativeMetadata = tasks.register<JavaExec>("generateHarmoniaNativeMetadata") {
    group = "build"
    description = "Generates exact native resource metadata from generated application registry providers."
    dependsOn("compileJava", "processResources")
    classpath = files(
        sourceSets.named("main").map { it.output.classesDirs },
        sourceSets.named("main").map { it.output.resourcesDir },
        configurations.runtimeClasspath,
    )
    mainClass.set("dev.harmonia.micronaut.aot.HarmoniaNativeResourceConfigurationGenerator")
    args(harmoniaNativeMetadata.get().asFile.absolutePath)
    outputs.file(harmoniaNativeMetadata)
}

sourceSets.named("main") {
    output.dir(mapOf("builtBy" to generateHarmoniaNativeMetadata), harmoniaNativeMetadataDirectory)
}

graalvmNative {
    binaries {
        named("main") {
            imageName.set("micronaut-native-conformance")
        }
    }
}

tasks.register<Exec>("nativeConformance") {
    group = "verification"
    description = "Builds and runs the Micronaut GraalVM native conformance executable."
    dependsOn("nativeCompile")
    executable(layout.buildDirectory.file("native/nativeCompile/micronaut-native-conformance").get().asFile)
}

tasks.named("nativeCompile") {
    dependsOn(generateHarmoniaNativeMetadata)
}

tasks.named("jar") {
    dependsOn(generateHarmoniaNativeMetadata)
}

tasks.named("compileTestJava") {
    dependsOn(generateHarmoniaNativeMetadata)
}

tasks.named<Test>("test") {
    dependsOn(generateHarmoniaNativeMetadata)
    systemProperty("harmonia.native.metadata", harmoniaNativeMetadata.get().asFile.absolutePath)
}
