plugins {
    id("java")
    id("io.github.marccollin.harmonia")
}

dependencies {
    implementation(project(":library"))
}

harmonia {
    moduleId.set("example:app")
}
