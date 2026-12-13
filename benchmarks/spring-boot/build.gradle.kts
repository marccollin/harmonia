plugins {
    application
    id("io.github.marccollin.harmonia")
    id("gg.jte.gradle") version "3.2.1"
}

dependencies {
    implementation(project(":harmonia-spring-boot-starter"))
    implementation(platform(libs.spring.boot.bom))
    implementation(libs.spring.boot.web)
    implementation("org.springframework.boot:spring-boot-starter-thymeleaf")
    implementation("gg.jte:jte:3.2.1")
    testImplementation(libs.spring.boot.test)
    testImplementation(platform(libs.junit.bom))
    testImplementation("org.jsoup:jsoup:1.21.2")
}

val withThim = providers.gradleProperty("withThim").map(String::toBoolean).getOrElse(false)
if (withThim) {
    dependencyLocking {
        lockFile.set(file("gradle-thim.lockfile"))
    }
    dependencies {
        implementation("dev.harmonia.benchmarks:orders-thim:0.1.0")
    }
    java.toolchain.languageVersion.set(JavaLanguageVersion.of(27))
    tasks.withType<JavaCompile>().configureEach {
        options.release.set(17)
    }
    configurations.matching { it.isCanBeResolved }.configureEach {
        attributes.attribute(TargetJvmVersion.TARGET_JVM_VERSION_ATTRIBUTE, 27)
    }
    sourceSets.main {
        java.srcDir("src/thim/java")
    }
}

tasks.withType<Test>().configureEach {
    systemProperty("benchmark.thim.enabled", withThim)
}

application {
    mainClass = "dev.harmonia.benchmarks.spring.BenchmarkApplication"
}

harmonia {
    moduleId.set("dev.harmonia:spring-boot-benchmark")
    templateRoots.set(listOf("src/main/harmonia"))
}

sourceSets.main {
    resources.srcDir("src/main/harmonia")
}

jte {
    sourceDirectory.set(file("src/main/jte").toPath())
    contentType.set(gg.jte.ContentType.Html)
    generate()
}
