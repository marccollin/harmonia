plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-api"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
