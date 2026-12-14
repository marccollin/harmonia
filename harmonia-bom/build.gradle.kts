plugins {
    `java-platform`
    `maven-publish`
}

javaPlatform {
    allowDependencies()
}

dependencies {
    constraints {
        api(project(":harmonia-api"))
        api(project(":harmonia-core"))
        api(project(":harmonia-processor"))
        api(project(":harmonia-build-tools"))
        api(project(":harmonia-forms"))
        api(project(":harmonia-spring-boot-starter"))
        api(project(":harmonia-quarkus-runtime"))
        api(project(":harmonia-micronaut"))
    }
}
