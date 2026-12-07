plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-api"))
    testImplementation(project(":harmonia-forms"))
    testImplementation(project(":harmonia-testkit"))
    testImplementation(project(":harmonia-gradle-plugin"))
    testImplementation(project(":harmonia-spring-boot-starter"))
    testImplementation(project(":harmonia-quarkus:runtime"))
    testImplementation(project(":harmonia-micronaut"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
