def classes = new File(basedir, 'target/classes')
assert new File(classes, 'META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider').isFile()
assert new File(classes, 'dev/harmonia/generated').isDirectory()
