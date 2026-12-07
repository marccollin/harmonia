plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-core"))
    implementation(platform(libs.junit.bom))
    implementation(libs.bundles.junit)
}
