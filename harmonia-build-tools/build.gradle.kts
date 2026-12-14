plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-api"))
    api(project(":harmonia-core"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
