plugins {
    id("java")
    id("io.github.marccollin.harmonia")
}

group = "example"

harmonia {
    moduleId.set("example:tier2-entrypoint")
}
