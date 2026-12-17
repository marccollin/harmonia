import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.compile.JavaCompile
import org.gradle.jvm.toolchain.JavaLanguageVersion

plugins {
    `java-gradle-plugin`
}

fun Project.configureJava17() {
    extensions.configure<JavaPluginExtension> {
        toolchain {
            languageVersion = JavaLanguageVersion.of(17)
        }
    }
    tasks.withType<JavaCompile>().configureEach {
        options.release = 17
        options.encoding = "UTF-8"
        options.compilerArgs.addAll(listOf("-Xlint:all", "-Werror"))
    }
}

// This build is included by the main build and also compiles its shared modules. Separate output
// directories keep the two builds from producing and consuming the same files undeclared.
if (gradle.parent != null) {
    allprojects {
        val project = this
        project.layout.buildDirectory.set(project.layout.projectDirectory.dir("build/included-build"))
    }
}

configureJava17()
subprojects {
    plugins.withId("java") {
        configureJava17()
    }
}

gradlePlugin {
    plugins {
        create("harmonia") {
            id = "io.github.marccollin.harmonia"
            implementationClass = "dev.harmonia.gradle.HarmoniaPlugin"
        }
    }
}

dependencies {
    implementation(project(":harmonia-core"))
    implementation(project(":harmonia-build-tools"))
    implementation(project(":harmonia-processor"))
    testImplementation(platform(libs.junit.bom))
    testImplementation(libs.bundles.junit)
    testImplementation(gradleTestKit())
}

val functionalTest = sourceSets.create("functionalTest")

configurations[functionalTest.implementationConfigurationName].extendsFrom(configurations.testImplementation.get())
configurations[functionalTest.runtimeOnlyConfigurationName].extendsFrom(configurations.testRuntimeOnly.get())

val functionalTestTask = tasks.register<Test>("functionalTest") {
    description = "Runs Gradle TestKit functional tests."
    group = "verification"
    testClassesDirs = functionalTest.output.classesDirs
    classpath = functionalTest.runtimeClasspath
    shouldRunAfter(tasks.test)
}

tasks.check {
    dependsOn(functionalTestTask)
}
