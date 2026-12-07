plugins {
    application
    alias(libs.plugins.quarkus)
}

dependencies {
    implementation(project(":harmonia-quarkus:runtime"))
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(libs.quarkus.rest)
}

application {
    mainClass = "io.quarkus.bootstrap.runner.QuarkusEntryPoint"
}

tasks.named<JavaExec>("run") {
    dependsOn("quarkusBuild")
    classpath = files(layout.buildDirectory.file("quarkus-app/quarkus-run.jar"))
}
