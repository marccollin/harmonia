pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositories {
        mavenCentral()
    }
    versionCatalogs {
        create("libs") {
            from(files("../gradle/libs.versions.toml"))
        }
    }
}

rootProject.name = "harmonia-gradle-plugin"

include(":harmonia-api", ":harmonia-core", ":harmonia-processor", ":harmonia-build-tools")

project(":harmonia-api").projectDir = file("../harmonia-api")
project(":harmonia-core").projectDir = file("../harmonia-core")
project(":harmonia-processor").projectDir = file("../harmonia-processor")
project(":harmonia-build-tools").projectDir = file("../harmonia-build-tools")
