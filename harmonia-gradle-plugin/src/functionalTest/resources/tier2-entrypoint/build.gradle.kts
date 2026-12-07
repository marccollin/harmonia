plugins {
    id("java")
    id("dev.harmonia")
}

group = "example"

harmonia {
    moduleId.set("example:tier2-entrypoint")
}
