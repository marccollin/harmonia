def classes = new File(basedir, 'target/classes')
assert new File(classes, 'META-INF/services/dev.harmonia.api.registry.ComponentRegistryProvider').isFile()
assert new File(classes, 'dev/harmonia/generated').isDirectory()

// Generated renderers are compiled by the plugin and used at runtime.
assert classes.list().contains('dev') && new File(classes, 'dev/harmonia/generated').list().any { it.contains('Compiled') && it.endsWith('.class') }

def version = (new File(basedir, 'pom.xml').text =~ /<artifactId>harmonia-core<\/artifactId>\s*<version>([^<]+)</)[0][1]
def jar = { String artifact ->
    new File(localRepositoryPath, "io/github/marccollin/${artifact}/${version}/${artifact}-${version}.jar").toURI().toURL()
}
def loader = new URLClassLoader([classes.toURI().toURL(), jar('harmonia-api'), jar('harmonia-core')] as URL[], ClassLoader.platformClassLoader)
def provider = ServiceLoader.load(loader.loadClass('dev.harmonia.api.registry.ComponentRegistryProvider'), loader).iterator().next()
def registry = provider.registry()
assert !registry.compiledTemplates().isEmpty()
def resources = loader.loadClass('dev.harmonia.core.RegistryTemplateLoader').load(registry, loader)
def engineClass = loader.loadClass('dev.harmonia.core.HarmoniaTemplateEngine')
def context = loader.loadClass('dev.harmonia.api.render.RenderContext').strict([:])
def render = { boolean compiled ->
    engineClass.getConstructor(Map, registry.class.interfaces.find { it.name == 'dev.harmonia.api.registry.ComponentRegistry' }, boolean)
            .newInstance(resources, registry, compiled).renderTemplate('templates/page.html', context)
}
def interpreted = render(false)
assert interpreted.contains('<h2>Welcome</h2>')
assert render(true) == interpreted

assert !new File(classes, 'dev/harmonia/generated/HarmoniaExampleAppCompiled9.class').exists()
