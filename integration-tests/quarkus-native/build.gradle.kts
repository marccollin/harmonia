import java.util.zip.ZipFile

plugins {
    alias(libs.plugins.quarkus)
    java
}

dependencies {
    implementation(project(":harmonia-quarkus:runtime"))
    implementation(project(":harmonia-quarkus:deployment"))
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(libs.quarkus.arc)
    testImplementation(project(":harmonia-testkit"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}

val nativeRunnerJar = layout.buildDirectory.file(
    "quarkus-native-conformance-native-image-source-jar/quarkus-native-conformance-runner.jar")
val verifyNativeResourceRegistration = tasks.register("verifyNativeResourceRegistration") {
    group = "verification"
    description = "Verifies that Quarkus native packaging retains generated Harmonia template resources."
    dependsOn("quarkusBuild")
    inputs.file(nativeRunnerJar)
    doLast {
        ZipFile(nativeRunnerJar.get().asFile).use { archive ->
            val resourceConfig = checkNotNull(archive.getEntry("META-INF/native-image/resource-config.json")) {
                "Quarkus native resource configuration was not generated"
            }
            val configuration = archive.getInputStream(resourceConfig).bufferedReader().readText()
            check(configuration.contains("\\\\Qviews/native-greeting.html\\\\E")) {
                "Generated Harmonia template resource was not registered for Quarkus native packaging"
            }
        }
    }
}

tasks.register<Exec>("nativeConformance") {
    group = "verification"
    description = "Builds and runs the Quarkus native conformance executable."
    dependsOn(verifyNativeResourceRegistration)
    executable(layout.buildDirectory.file("quarkus-native-conformance-runner").get().asFile)
}
