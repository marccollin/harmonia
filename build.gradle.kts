import org.gradle.api.artifacts.component.ModuleComponentIdentifier
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.bundling.AbstractArchiveTask
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.api.tasks.testing.Test
import org.gradle.jvm.toolchain.JavaLanguageVersion

plugins {
    base
}

group = "dev.harmonia"
version = "0.1.0-SNAPSHOT"

subprojects {
    group = rootProject.group
    version = rootProject.version

    dependencyLocking {
        lockAllConfigurations()
    }

    plugins.withId("java") {
        dependencies.add("testRuntimeOnly", "org.junit.platform:junit-platform-launcher:1.13.4")

        extensions.configure<JavaPluginExtension> {
            toolchain {
                languageVersion = JavaLanguageVersion.of(17)
            }
            withSourcesJar()
            withJavadocJar()
        }

        tasks.withType<JavaCompile>().configureEach {
            options.release = 17
            options.encoding = "UTF-8"
            options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
        }

        tasks.withType<Test>().configureEach {
            useJUnitPlatform()
        }
    }

    tasks.withType<AbstractArchiveTask>().configureEach {
        isPreserveFileTimestamps = false
        isReproducibleFileOrder = true
    }
}

val verifyCoreRuntimeDependencies = tasks.register("verifyCoreRuntimeDependencies") {
    group = "verification"
    description = "Rejects external runtime dependencies from harmonia-api and harmonia-core."

    doLast {
        listOf(project(":harmonia-api"), project(":harmonia-core")).forEach { target ->
            val externalDependencies = target.configurations
                .getByName("runtimeClasspath")
                .incoming
                .resolutionResult
                .allComponents
                .map { it.id }
                .filterIsInstance<ModuleComponentIdentifier>()

            check(externalDependencies.isEmpty()) {
                "${target.path} has external runtime dependencies: $externalDependencies"
            }
        }
    }
}

tasks.named("check") {
    dependsOn(verifyCoreRuntimeDependencies)
}

tasks.register("verifyJava21") {
    group = "verification"
    description = "Runs the full verification build using a Java 21 Gradle runtime."
    dependsOn("check")
    doFirst {
        check(JavaVersion.current().isCompatibleWith(JavaVersion.VERSION_21)) {
            "verifyJava21 must be run with Java 21 or newer"
        }
    }
}

tasks.register("frameworkIntegrationTest") {
    group = "verification"
    dependsOn(
        ":integration-tests:spring-jvm:check",
        ":integration-tests:quarkus-jvm:check",
        ":integration-tests:micronaut-jvm:check",
    )
}

val verifyNativeImageToolchain = tasks.register("verifyNativeImageToolchain") {
    group = "verification"
    description = "Verifies that GraalVM Native Image is installed before native conformance runs."
    doLast {
        val graalVmHome = System.getenv("GRAALVM_HOME")
        val nativeImage = sequenceOf(
            graalVmHome?.let { file("$it/bin/native-image") },
            file(System.getProperty("java.home")).resolve("bin/native-image"),
        ).filterNotNull().firstOrNull { it.canExecute() }
        check(nativeImage != null) {
            "Native conformance requires GraalVM Native Image. Install native-image or set GRAALVM_HOME to a GraalVM distribution."
        }
    }
}

fun registerNativeConformance(name: String, projectPath: String) = tasks.register(name) {
    group = "verification"
    description = "Runs $projectPath native-image conformance after verifying the GraalVM toolchain."
    dependsOn(verifyNativeImageToolchain, "$projectPath:nativeConformance")
    project(projectPath).tasks.named("nativeConformance") {
        mustRunAfter(verifyNativeImageToolchain)
    }
}

val nativeSpringTest = registerNativeConformance("nativeSpringTest", ":integration-tests:spring-native")
val nativeQuarkusTest = registerNativeConformance("nativeQuarkusTest", ":integration-tests:quarkus-native")
val nativeMicronautTest = registerNativeConformance("nativeMicronautTest", ":integration-tests:micronaut-native")

tasks.register("nativeAllTest") {
    group = "verification"
    description = "Runs all explicit framework native-image conformance lifecycles."
    dependsOn(nativeSpringTest, nativeQuarkusTest, nativeMicronautTest)
}

tasks.register("docsTest") {
    group = "verification"
    description = "Compiles framework documentation samples and runs executable documentation snippets."
    dependsOn(
        ":integration-tests:docs-snippets:check",
        ":samples:spring:classes",
        ":samples:quarkus:classes",
        ":samples:micronaut:classes",
    )
}
