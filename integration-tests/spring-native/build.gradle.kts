import org.gradle.api.tasks.compile.JavaCompile

plugins {
    alias(libs.plugins.spring.boot)
    alias(libs.plugins.graalvm.native)
    java
}

dependencies {
    implementation(project(":harmonia-spring-boot-starter"))
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.web)
    testImplementation(project(":harmonia-testkit"))
    testImplementation(libs.spring.boot.test)
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
}

tasks.named<JavaCompile>("compileAotJava") {
    options.compilerArgs.remove("-Werror")
}

graalvmNative {
    binaries {
        named("main") {
            imageName.set("spring-native-conformance")
        }
    }
}

tasks.register<Exec>("nativeConformance") {
    group = "verification"
    description = "Builds and runs the Spring Boot GraalVM native conformance executable."
    dependsOn("nativeCompile")
    executable(layout.buildDirectory.file("native/nativeCompile/spring-native-conformance").get().asFile)
}
