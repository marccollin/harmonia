plugins {
    application
}

dependencies {
    implementation(project(":harmonia-spring-boot-starter"))
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.web)
}

application {
    mainClass = "dev.harmonia.samples.spring.SpringSample"
}
