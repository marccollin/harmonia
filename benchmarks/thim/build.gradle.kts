plugins {
    `java-library`
}

group = "dev.harmonia.benchmarks"
version = "0.1.0"

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(27))
    }
}

dependencyLocking {
    lockAllConfigurations()
}

val thimRunner = configurations.create("thimRunner")
val thimProcessor = configurations.create("thimProcessor")

dependencies {
    api("no.beint.thim:runtime:0.13.0")
    add(thimProcessor.name, "no.beint.thim:compiler:0.13.0")
    add(thimRunner.name, "com.google.devtools.ksp:symbol-processing-aa-embeddable:2.3.12")
    add(thimRunner.name, "com.google.devtools.ksp:symbol-processing-common-deps:2.3.12")
    add(thimRunner.name, "com.google.devtools.ksp:symbol-processing-api:2.3.12")
    add(thimRunner.name, "org.jetbrains.kotlin:kotlin-stdlib:2.4.20")
    add(thimRunner.name, "org.jetbrains.kotlinx:kotlinx-coroutines-core-jvm:1.10.2")
}

val generated = layout.buildDirectory.dir("generated/thim")
val compileThim = tasks.register<JavaExec>("compileThim") {
    description = "Compiles the benchmark template using Thim's published KSP compiler."
    javaLauncher.set(javaToolchains.launcherFor {
        languageVersion.set(JavaLanguageVersion.of(27))
    })
    classpath = thimRunner
    mainClass.set("com.google.devtools.ksp.cmdline.KSPJvmMain")
    jvmArgs("--sun-misc-unsafe-memory-access=allow")
    inputs.files(fileTree("src/main/java"), fileTree("src/main/resources/templates"))
    inputs.files(thimProcessor, configurations.compileClasspath)
    outputs.dir(generated)
    doFirst {
        val base = generated.get().asFile
        listOf("java", "kotlin", "resources", "classes", "empty-kotlin", "caches")
            .forEach { base.resolve(it).mkdirs() }
        val processorOptions = mapOf(
            "thim.templates" to file("src/main/resources/templates").absolutePath,
            "thim.messages" to file("src/main/resources/i18n").absolutePath,
            "thim.package" to "dev.harmonia.benchmarks.thim.generated",
            "thim.registry" to "BenchmarkTemplates",
            "thim.modelPackages" to "dev.harmonia.benchmarks.thim",
            "thim.defaultLocale" to "en",
            "thim.strictTemplates" to "true",
            // The benchmark fixtures use read-only Java Lists, like the other engines.
            "thim.strictModels" to "false",
            "thim.generateMessages" to "false",
        ).entries.joinToString(File.pathSeparator) { "${it.key}=${it.value}" }
        args = listOf(
            "-java-source-roots=${file("src/main/java").absolutePath}",
            "-java-output-dir=${base.resolve("java")}",
            "-jdk-home=${javaLauncher.get().metadata.installationPath.asFile}",
            "-jvm-target=26",
            "-module-name=orders-thim",
            "-source-roots=${base.resolve("empty-kotlin")}",
            "-project-base-dir=${projectDir}",
            "-output-base-dir=$base",
            "-caches-dir=${base.resolve("caches")}",
            "-class-output-dir=${base.resolve("classes")}",
            "-kotlin-output-dir=${base.resolve("kotlin")}",
            "-resource-output-dir=${base.resolve("resources")}",
            "-libraries=${configurations.compileClasspath.get().asPath}",
            "-language-version=2.3",
            "-api-version=2.3",
            "-processor-options=$processorOptions",
            thimProcessor.asPath,
        )
    }
}

sourceSets.main {
    java.srcDir(compileThim.map { generated.get().dir("java") })
    resources.srcDir(compileThim.map { generated.get().dir("resources") })
    resources.exclude("templates/**")
}
