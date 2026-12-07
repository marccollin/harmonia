plugins {
    `java-library`
}

dependencies {
    testImplementation(project(":harmonia-testkit"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
