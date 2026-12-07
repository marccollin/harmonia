plugins {
    `java-library`
}

dependencies {
    implementation(project(":harmonia-api"))
    implementation(project(":harmonia-api"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}
