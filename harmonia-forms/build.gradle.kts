plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-api"))
    implementation(project(":harmonia-core"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
