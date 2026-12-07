plugins {
    `java-library`
}

dependencies {
    implementation(project(":harmonia-quarkus:runtime"))
    implementation(enforcedPlatform(libs.quarkus.bom))
    implementation(libs.quarkus.core.deployment)
    implementation(libs.quarkus.arc.deployment)
    testImplementation(project(":harmonia-testkit"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
