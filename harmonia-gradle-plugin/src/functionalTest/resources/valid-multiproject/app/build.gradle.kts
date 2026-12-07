plugins {
    id("java")
    id("dev.harmonia")
}

dependencies {
    implementation(project(":library"))
}

harmonia {
    moduleId.set("example:app")
}
