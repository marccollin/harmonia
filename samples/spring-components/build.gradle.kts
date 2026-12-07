plugins {
    application
}

dependencies {
    implementation(project(":harmonia-spring-boot-starter"))
    implementation(project(":samples:spring-components-library")) {
        attributes {
            attribute(
                LibraryElements.LIBRARY_ELEMENTS_ATTRIBUTE,
                objects.named(LibraryElements.JAR),
            )
        }
    }
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.web)
}

application {
    mainClass = "dev.harmonia.samples.components.ComponentStoreSample"
}
