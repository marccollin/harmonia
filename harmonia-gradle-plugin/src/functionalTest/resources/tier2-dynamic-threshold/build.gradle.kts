plugins {
    id("java")
    id("io.github.marccollin.harmonia")
}

group = "example"

harmonia {
    moduleId.set("example:tier2-dynamic")
    maxDynamicPercent.set(providers.gradleProperty("maxDynamic").map(String::toInt).orElse(100))
}
