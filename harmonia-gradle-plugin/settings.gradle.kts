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

include(":harmonia-api", ":harmonia-core", ":harmonia-processor")

project(":harmonia-api").projectDir = file("../harmonia-api")
project(":harmonia-core").projectDir = file("../harmonia-core")
project(":harmonia-processor").projectDir = file("../harmonia-processor")
