plugins {
    `java-library`
    alias(libs.plugins.quarkus)
}

dependencies {
    testImplementation(project(":harmonia-quarkus:runtime"))
    testImplementation(project(":harmonia-quarkus:deployment"))
    testImplementation(project(":harmonia-testkit"))
    testImplementation(project(":integration-tests:conformance-fixtures"))
    testImplementation(enforcedPlatform(libs.quarkus.bom))
    testImplementation(libs.quarkus.arc)
    testImplementation(libs.quarkus.rest)
    testImplementation(libs.quarkus.junit5)
    testImplementation(libs.quarkus.rest.assured)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
