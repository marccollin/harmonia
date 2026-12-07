plugins {
    `java-library`
}

dependencies {
    api(project(":harmonia-core"))
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.autoconfigure)
    implementation(libs.spring.webmvc)
    compileOnly(libs.jakarta.servlet.api)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
    testImplementation(libs.spring.boot.test)
    testImplementation(libs.jakarta.servlet.api)
}
