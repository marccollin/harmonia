pluginManagement {
    // Build the in-repository plugin as an included build so subprojects can use
    // the plugins DSL without trying to put a project dependency on buildscript.
    includeBuild("harmonia-gradle-plugin") {
        name = "harmonia-build-logic"
    }
    repositories {
        // Central first: the plugin portal is intermittently unreachable from CI runners.
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
    }
    // CI tests another Spring Boot line with -PspringBootVersion=<version>.
    providers.gradleProperty("springBootVersion").orNull?.let { springBootVersion ->
        versionCatalogs {
            create("libs") {
                version("spring-boot", springBootVersion)
            }
        }
    }
}

rootProject.name = "harmonia"

if (providers.gradleProperty("withThim").map(String::toBoolean).getOrElse(false)) {
    require(JavaVersion.current().isCompatibleWith(JavaVersion.toVersion(27))) {
        "The Thim benchmark requires JDK 27 or newer. Set JAVA_HOME before using -PwithThim=true."
    }
    includeBuild("benchmarks/thim")
}

include(
    "harmonia-bom",
    "harmonia-api",
    "harmonia-core",
    "harmonia-processor",
    "harmonia-build-tools",
    "harmonia-gradle-plugin",
    "harmonia-forms",
    "harmonia-spring-boot-starter",
    "harmonia-quarkus-runtime",
    "harmonia-quarkus-deployment",
    "harmonia-micronaut",
    "harmonia-testkit",
    "integration-tests:conformance-fixtures",
    "integration-tests:spring-jvm",
    "integration-tests:spring-webflux-jvm",
    "integration-tests:spring-native",
    "integration-tests:quarkus-jvm",
    "integration-tests:quarkus-native",
    "integration-tests:micronaut-jvm",
    "integration-tests:micronaut-native",
    "integration-tests:docs-snippets",
    "samples:spring",
    "samples:spring-components-library",
    "samples:spring-components",
    "samples:quarkus",
    "samples:micronaut",
    "benchmarks:spring-boot",
)

project(":harmonia-quarkus-runtime").projectDir = file("harmonia-quarkus/runtime")
project(":harmonia-quarkus-deployment").projectDir = file("harmonia-quarkus/deployment")
