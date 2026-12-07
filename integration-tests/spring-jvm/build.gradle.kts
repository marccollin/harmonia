plugins {
    `java-library`
}

dependencies {
    testImplementation(project(":harmonia-spring-boot-starter"))
    testImplementation(project(":harmonia-testkit"))
    testImplementation(project(":integration-tests:conformance-fixtures"))
    testImplementation(platform(libs.spring.boot.bom))
    testImplementation(libs.spring.boot.test)
    testImplementation(libs.spring.boot.web)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
