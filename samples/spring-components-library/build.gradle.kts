plugins {
    `java-library`
    id("io.github.marccollin.harmonia")
}

dependencies {
    api(project(":harmonia-api"))
}

harmonia {
    moduleId.set("dev.harmonia:spring-components-library")
    templateRoots.set(listOf("src/main/resources"))
}

val registrySourceDirectory = layout.buildDirectory.dir("generated/sources/harmoniaRegistry/java/dev/harmonia/generated")

tasks.register("verifyGeneratedHarmoniaRegistry") {
    group = "verification"
    description = "Verifies that annotations and templates generate the component library registry."
    dependsOn("generateHarmoniaRegistrySources")
    doLast {
        val source = registrySourceDirectory.get()
            .file("HarmoniaDevHarmoniaSpringComponentsLibraryModuleRegistry.java").asFile
        check(source.isFile) { "Expected the generated Harmonia module registry." }
        val content = source.readText()
        listOf(
            "\"activity-timeline\"",
            "\"alert-banner\"",
            "\"app-shell\"",
            "\"content-panel\"",
            "\"metric-card\"",
            "\"order-row\"",
            "\"product-card\"",
            "\"status-badge\"",
            "new dev.harmonia.api.registry.SlotContract(\"default\",false,false)",
            "new dev.harmonia.api.registry.SlotContract(\"actions\",false,true)",
            "\"status-badge\"))",
            "\"views/syntax.html\"",
            "\"views/store.html\"",
            "RegistryVersion(1, 1)",
            "StaticTypeContract(\"dev.harmonia.samples.components.Product\"",
            "TemplateEntryPointContract(\"views/store.html\"",
        ).forEach { expected ->
            check(content.contains(expected)) { "Generated module registry is missing $expected" }
        }
        val productTemplate = layout.projectDirectory.file(
            "src/main/resources/components/product-card.html").asFile.readText()
        check(productTemplate.contains("\${product.name}"))
        check(!productTemplate.contains("\${product.name2}"))
        val invalidRegression = layout.projectDirectory.file(
            "src/tier2Regression/resources/components/product-card.html").asFile.readText()
        check(invalidRegression.contains("\${product.name2}"))
        val generatedProductMembers = Regex("""StaticMemberContract\("([^"]+)"""")
            .findAll(content.substringAfter("StaticTypeContract(\"dev.harmonia.samples.components.Product\""))
            .map { it.groupValues[1] }
            .toSet()
        val invalidMember = Regex("""\$\{product\.([A-Za-z_][A-Za-z0-9_]*)}""")
            .find(invalidRegression)
            ?.groupValues
            ?.get(1)
            ?: error("Expected an invalid product member fixture")
        val diagnostic = if (invalidMember in generatedProductMembers) "VALID" else "UNKNOWN_MEMBER"
        check(diagnostic == "UNKNOWN_MEMBER") {
            "Expected UNKNOWN_MEMBER for product.$invalidMember"
        }
    }
}

tasks.named("check") {
    dependsOn("verifyGeneratedHarmoniaRegistry")
}
